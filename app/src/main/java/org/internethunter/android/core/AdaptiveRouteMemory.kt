package org.internethunter.android.core

import org.internethunter.android.profiles.ProfileRecord
import org.json.JSONObject
import kotlin.math.min

/** Local, network-bucketed route learning. Persists only profile IDs and aggregate health. */
class AdaptiveRouteMemory(
    private val loadJson: () -> String? = { null },
    private val saveJson: (String) -> Unit = {},
) {
    private data class Health(
        val successes: Int = 0, val failures: Int = 0, val streak: Int = 0,
        val latency: Double? = null, val lastSuccess: Long = 0L,
        val updated: Long = 0L, val cooldownUntil: Long = 0L,
    )
    private val lock = Any()
    private var networks: MutableMap<String, MutableMap<String, Health>> = parse(loadJson())

    fun record(networkKey: String, profileId: String, success: Boolean, latencyMs: Long?, nowMs: Long = System.currentTimeMillis()) =
        synchronized(lock) {
            if (profileId.isBlank()) return@synchronized
            val key = normalize(networkKey)
            val profiles = networks.getOrPut(key) { linkedMapOf() }
            val old = profiles[profileId] ?: Health()
            val latency = latencyMs?.takeIf { it in 0L..120_000L }?.toDouble()
            val next = if (success) {
                val average = when {
                    latency == null -> old.latency
                    old.latency == null -> latency
                    else -> old.latency * 0.65 + latency * 0.35
                }
                old.copy(successes = (old.successes + 1).coerceAtMost(40), streak = 0,
                    latency = average, lastSuccess = nowMs, updated = nowMs, cooldownUntil = 0L)
            } else {
                val streak = (old.streak + 1).coerceAtMost(8)
                old.copy(failures = (old.failures + 1).coerceAtMost(40), streak = streak,
                    updated = nowMs, cooldownUntil = nowMs + min(30_000L * (1L shl (streak - 1)), MAX_COOLDOWN_MS))
            }
            profiles[profileId] = next
            prune(nowMs)
            saveJson(serialize())
        }

    fun rank(networkKey: String, candidates: List<ProfileRecord>, nowMs: Long = System.currentTimeMillis()): List<ProfileRecord> =
        synchronized(lock) {
            if (candidates.size < 2) return@synchronized candidates
            val health = networks[normalize(networkKey)].orEmpty()
            if (health.isEmpty()) return@synchronized candidates.sortedBy { it.priority }
            candidates.sortedWith(
                compareBy<ProfileRecord> { if ((health[it.id]?.cooldownUntil ?: 0L) > nowMs) 1 else 0 }
                    .thenBy { score(health[it.id], it.priority, nowMs) }
                    .thenBy { it.priority }
            )
        }

    private fun score(h: Health?, priority: Int, now: Long): Double {
        if (h == null) return 32.0 + priority.coerceIn(0, 1000) * 0.01
        val attempts = (h.successes + h.failures).coerceAtLeast(1)
        val failures = (h.failures + 1.0) / (attempts + 2.0)
        val latency = (h.latency ?: 2_000.0).coerceIn(0.0, 10_000.0) / 500.0
        val successes = min(h.successes, 10) * 1.5
        val fresh = if (h.lastSuccess > 0L && now - h.lastSuccess in 0L..DAY_MS) 3.0 else 0.0
        return failures * 55.0 + latency - successes - fresh + priority.coerceIn(0, 1000) * 0.01
    }

    private fun prune(now: Long) {
        networks.values.forEach { map ->
            map.entries.removeAll { now - it.value.updated > MAX_AGE_MS }
            if (map.size > MAX_PROFILES) {
                val keep = map.entries.sortedByDescending { it.value.updated }.take(MAX_PROFILES).map { it.key }.toSet()
                map.keys.retainAll(keep)
            }
        }
        networks.entries.removeAll { it.value.isEmpty() }
        if (networks.size > MAX_NETWORKS) {
            val keep = networks.entries.sortedByDescending { e -> e.value.values.maxOfOrNull { it.updated } ?: 0L }
                .take(MAX_NETWORKS).map { it.key }.toSet()
            networks.keys.retainAll(keep)
        }
    }

    private fun serialize(): String = JSONObject().apply {
        networks.forEach { (network, profiles) ->
            put(network, JSONObject().apply {
                profiles.forEach { (id, h) ->
                    put(id, JSONObject().put("successes", h.successes).put("failures", h.failures)
                        .put("streak", h.streak).put("latency", h.latency ?: -1.0)
                        .put("lastSuccess", h.lastSuccess).put("updated", h.updated)
                        .put("cooldownUntil", h.cooldownUntil))
                }
            })
        }
    }.toString()

    private fun parse(json: String?): MutableMap<String, MutableMap<String, Health>> {
        val root = runCatching { JSONObject(json ?: "{}") }.getOrNull() ?: return linkedMapOf()
        val result = linkedMapOf<String, MutableMap<String, Health>>()
        val nets = root.keys()
        while (nets.hasNext()) {
            val net = nets.next()
            val raw = root.optJSONObject(net) ?: continue
            val profiles = linkedMapOf<String, Health>()
            val ids = raw.keys()
            while (ids.hasNext()) {
                val id = ids.next()
                val h = raw.optJSONObject(id) ?: continue
                profiles[id] = Health(
                    h.optInt("successes").coerceIn(0, 40), h.optInt("failures").coerceIn(0, 40),
                    h.optInt("streak").coerceIn(0, 8), h.optDouble("latency", -1.0).takeIf { it >= 0.0 },
                    h.optLong("lastSuccess"), h.optLong("updated"), h.optLong("cooldownUntil")
                )
            }
            if (profiles.isNotEmpty()) result[normalize(net)] = profiles
        }
        return result
    }

    private fun normalize(key: String) = key.trim().lowercase().take(80).ifBlank { "unknown" }

    companion object {
        private const val DAY_MS = 86_400_000L
        private const val MAX_AGE_MS = 30L * DAY_MS
        private const val MAX_COOLDOWN_MS = 600_000L
        private const val MAX_NETWORKS = 6
        private const val MAX_PROFILES = 100
    }
}
