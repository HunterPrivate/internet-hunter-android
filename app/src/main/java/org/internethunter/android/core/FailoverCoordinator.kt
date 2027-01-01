package org.internethunter.android.core

import kotlinx.coroutines.delay
import org.internethunter.android.health.ConnectivityProbe
import org.internethunter.android.profiles.ProfileRecord

/** Hysteresis and bounded, network-aware route rotation; never trusts an unprobed route. */
class FailoverCoordinator(
    private val probe: suspend () -> ConnectivityProbe.Result = { ConnectivityProbe.check() },
    private val switchTo: suspend (ProfileRecord) -> Boolean,
    private val candidates: () -> List<ProfileRecord>,
    private val publish: (State) -> Unit,
    private val routeMemory: AdaptiveRouteMemory = AdaptiveRouteMemory(),
    private val networkKey: () -> String = { "default" },
    private val settleDelayMs: Long = SETTLE_DELAY_MS,
    private val switchCooldownMs: Long = SWITCH_COOLDOWN_MS,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    init {
        require(settleDelayMs >= 0) { "settleDelayMs cannot be negative" }
        require(switchCooldownMs >= 0) { "switchCooldownMs cannot be negative" }
    }
    data class State(val activeProfileId: String?, val isConnected: Boolean, val latencyMs: Long?, val message: String)

    @Volatile private var activeId: String? = null
    private var consecutiveFailures = 0
    private var lastSwitchAt = 0L

    suspend fun verifyActive(): Boolean {
        val result = probe()
        val active = activeId
        if (active != null) routeMemory.record(networkKey(), active, result.connected, result.latencyMs, clockMs())
        if (result.connected) {
            consecutiveFailures = 0
            publish(State(activeId, true, result.latencyMs, "اتصال اینترنت تأیید شد"))
            return true
        }
        consecutiveFailures++
        publish(State(activeId, false, null, "تونل فعال است اما اینترنت پاسخ نمی‌دهد"))
        return false
    }

    suspend fun recover(): Boolean {
        if (consecutiveFailures < FAILURE_THRESHOLD) return false
        val now = clockMs()
        if (now - lastSwitchAt < switchCooldownMs) return false
        lastSwitchAt = now
        val currentNetwork = networkKey()
        val allProfiles = candidates()
        val previous = allProfiles.firstOrNull { it.id == activeId }
        val options = routeMemory.rank(currentNetwork, allProfiles.filter { it.id != activeId }, now)
        for (candidate in options) {
            publish(State(activeId, false, null, "در حال آزمایش مسیر پشتیبان: " + candidate.name))
            if (!switchTo(candidate)) {
                routeMemory.record(currentNetwork, candidate.id, false, null, clockMs())
                continue
            }
            delay(settleDelayMs)
            val result = probe()
            routeMemory.record(currentNetwork, candidate.id, result.connected, result.latencyMs, clockMs())
            if (result.connected) {
                activeId = candidate.id
                consecutiveFailures = 0
                publish(State(activeId, true, result.latencyMs, "مسیر پشتیبان تأیید شد"))
                return true
            }
        }
        val restored = previous != null && runCatching { switchTo(previous) }.getOrDefault(false)
        if (restored) publish(State(previous!!.id, false, null, "مسیرهای پشتیبان ناموفق بودند؛ پروفایل قبلی بازگردانده شد"))
        else publish(State(activeId, false, null, "هیچ مسیر پشتیبان یا بازگردانی قابل‌دسترسی نیست"))
        return false
    }

    fun setActive(id: String?) { activeId = id; consecutiveFailures = 0 }

    companion object {
        const val FAILURE_THRESHOLD = 3
        const val SWITCH_COOLDOWN_MS = 20_000L
        const val SETTLE_DELAY_MS = 4_000L
    }
}
