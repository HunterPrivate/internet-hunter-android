package org.internethunter.android.core

import org.internethunter.android.profiles.ProfileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveRouteMemoryTest {
    private fun profile(id: String, priority: Int) = ProfileRecord(id, id, "vless", priority, 1L)

    @Test fun keepsPriorityOnANewNetwork() {
        val memory = AdaptiveRouteMemory()
        val profiles = listOf(profile("primary", 0), profile("backup", 10))
        assertEquals(listOf("primary", "backup"), memory.rank("wifi", profiles, 100L).map { it.id })
    }

    @Test fun promotesProvenFastRouteOverRepeatedFailure() {
        val memory = AdaptiveRouteMemory()
        repeat(5) { memory.record("wifi", "primary", false, null, 100L + it) }
        repeat(4) { memory.record("wifi", "backup", true, 85L, 200L + it) }
        val ranked = memory.rank("wifi", listOf(profile("primary", 0), profile("backup", 10)), 1_000L)
        assertEquals("backup", ranked.first().id)
    }

    @Test fun keepsWifiLearningSeparateFromCellular() {
        val memory = AdaptiveRouteMemory()
        repeat(4) { memory.record("wifi", "backup", true, 70L, 100L + it) }
        repeat(4) { memory.record("wifi", "primary", false, null, 200L + it) }
        val profiles = listOf(profile("primary", 0), profile("backup", 10))
        assertEquals("backup", memory.rank("wifi", profiles, 1_000L).first().id)
        assertEquals("primary", memory.rank("cellular", profiles, 1_000L).first().id)
    }

    @Test fun coolsDownRepeatedlyFailingRoute() {
        val memory = AdaptiveRouteMemory()
        repeat(3) { memory.record("wifi", "primary", false, null, 100L + it) }
        memory.record("wifi", "backup", true, 110L, 200L)
        assertEquals("backup", memory.rank("wifi", listOf(profile("primary", 0), profile("backup", 10)), 1_000L).first().id)
    }

    @Test fun reloadsPersistedHealthWithoutServerFields() {
        var saved: String? = null
        AdaptiveRouteMemory(loadJson = { saved }, saveJson = { saved = it }).record("wifi", "profile-1", true, 95L, 100L)
        val second = AdaptiveRouteMemory(loadJson = { saved }, saveJson = { saved = it })
        val ranked = second.rank("wifi", listOf(profile("profile-2", 0), profile("profile-1", 10)), 200L)
        assertEquals("profile-1", ranked.first().id)
        assertTrue(saved.orEmpty().contains("profile-1"))
        assertTrue(!saved.orEmpty().contains("server"))
    }
}
