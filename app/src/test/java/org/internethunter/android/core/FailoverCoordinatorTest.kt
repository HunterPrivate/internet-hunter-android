package org.internethunter.android.core

import kotlinx.coroutines.runBlocking
import org.internethunter.android.health.ConnectivityProbe
import org.internethunter.android.profiles.ProfileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailoverCoordinatorTest {
    private fun profile(id: String, priority: Int) = ProfileRecord(id, id, "vless", priority, 1L)
    private fun offline() = ConnectivityProbe.Result(false, null, null)
    private fun online(latency: Long = 120L) = ConnectivityProbe.Result(true, latency, "https://probe.test/")

    @Test
    fun restoresOriginalProfileWhenEveryBackupFails() = runBlocking {
        val primary = profile("primary", 0)
        val backupA = profile("backup-a", 10)
        val backupB = profile("backup-b", 20)
        val probes = ArrayDeque(listOf(offline(), offline(), offline(), offline(), offline()))
        val switches = mutableListOf<String>()
        val states = mutableListOf<FailoverCoordinator.State>()
        val coordinator = FailoverCoordinator(
            probe = { probes.removeFirst() },
            switchTo = { switches += it.id; true },
            candidates = { listOf(primary, backupA, backupB) },
            publish = { states += it },
            settleDelayMs = 0,
            switchCooldownMs = 0,
        )
        coordinator.setActive(primary.id)
        repeat(3) { assertFalse(coordinator.verifyActive()) }

        assertFalse(coordinator.recover())
        assertEquals(listOf("backup-a", "backup-b", "primary"), switches)
        assertEquals(primary.id, states.last().activeProfileId)
        assertFalse(states.last().isConnected)
        assertTrue(states.last().message.contains("بازگردانده شد"))
    }

    @Test
    fun selectsFirstReachableBackupAndReportsMeasuredLatency() = runBlocking {
        val primary = profile("primary", 0)
        val backupA = profile("backup-a", 10)
        val backupB = profile("backup-b", 20)
        val probes = ArrayDeque(listOf(offline(), offline(), offline(), offline(), online(83L)))
        val switches = mutableListOf<String>()
        val states = mutableListOf<FailoverCoordinator.State>()
        val coordinator = FailoverCoordinator(
            probe = { probes.removeFirst() },
            switchTo = { switches += it.id; true },
            candidates = { listOf(primary, backupA, backupB) },
            publish = { states += it },
            settleDelayMs = 0,
            switchCooldownMs = 0,
        )
        coordinator.setActive(primary.id)
        repeat(3) { assertFalse(coordinator.verifyActive()) }

        assertTrue(coordinator.recover())
        assertEquals(listOf("backup-a", "backup-b"), switches)
        assertEquals(backupB.id, states.last().activeProfileId)
        assertTrue(states.last().isConnected)
        assertEquals(83L, states.last().latencyMs)
    }

    @Test
    fun enforcesCooldownBetweenRecoveryRounds() = runBlocking {
        val primary = profile("primary", 0)
        val backup = profile("backup", 10)
        val probes = ArrayDeque(listOf(offline(), offline(), offline(), offline(), offline()))
        val switches = mutableListOf<String>()
        var now = 50_000L
        val coordinator = FailoverCoordinator(
            probe = { probes.removeFirst() },
            switchTo = { switches += it.id; true },
            candidates = { listOf(primary, backup) },
            publish = {},
            settleDelayMs = 0,
            switchCooldownMs = 20_000,
            clockMs = { now },
        )
        coordinator.setActive(primary.id)
        repeat(3) { coordinator.verifyActive() }
        assertFalse(coordinator.recover())
        val attemptedAfterFirstRound = switches.size
        now += 1_000L
        assertFalse(coordinator.recover())
        assertEquals(attemptedAfterFirstRound, switches.size)
    }
}
