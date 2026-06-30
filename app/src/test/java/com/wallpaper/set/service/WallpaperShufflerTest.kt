package com.hilamalu.oshiwall.service

import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperShufflerTest {

    private fun refs(vararg pairs: Pair<Long, Boolean>): List<ScheduleWallpaper> =
        pairs.map { (id, shown) -> ScheduleWallpaper(scheduleId = 1, wallpaperId = id, shownInCycle = shown) }

    @Test
    fun emptyPool_returnsNull() {
        assertNull(WallpaperShuffler.pickNext(emptyList(), lastWallpaperId = null))
    }

    @Test
    fun singleWallpaper_alwaysReturnsThatWallpaper() {
        val pool = refs(10L to false)
        repeat(5) {
            val pick = WallpaperShuffler.pickNext(pool, lastWallpaperId = 10L)
            assertNotNull(pick)
            assertEquals(10L, pick!!.wallpaperId)
        }
    }

    @Test
    fun allShown_triggersCycleReset() {
        val pool = refs(1L to true, 2L to true, 3L to true)
        val pick = WallpaperShuffler.pickNext(pool, lastWallpaperId = 99L)
        assertNotNull(pick)
        assertTrue(pick!!.cycleReset)
    }

    @Test
    fun unshownAvailable_doesNotReset() {
        val pool = refs(1L to true, 2L to false, 3L to true)
        val pick = WallpaperShuffler.pickNext(pool, lastWallpaperId = 1L)
        assertNotNull(pick)
        assertFalse(pick!!.cycleReset)
        // Only the unshown wallpaper (2) is a candidate.
        assertEquals(2L, pick.wallpaperId)
    }

    @Test
    fun cycleBoundary_avoidsImmediateRepeatOfLast() {
        // All shown -> reset. lastWallpaperId = 2 should be excluded when others exist.
        val pool = refs(1L to true, 2L to true, 3L to true)
        repeat(20) {
            // Force random to always pick index 0 of the candidate list.
            val pick = WallpaperShuffler.pickNext(pool, lastWallpaperId = 2L, random = { 0.0 })
            assertNotNull(pick)
            assertTrue(pick!!.wallpaperId != 2L)
        }
    }

    @Test
    fun fullCycle_showsEveryWallpaperOnceBeforeRepeating() {
        // Simulate the receiver loop driving the shuffle over a full cycle.
        val ids = listOf(1L, 2L, 3L, 4L)
        var state = ids.map { ScheduleWallpaper(scheduleId = 1, wallpaperId = it, shownInCycle = false) }
        var last: Long? = null
        val seen = mutableListOf<Long>()

        // A deterministic "random" cycling through candidates.
        var counter = 0
        val random = { (counter++ % 1000).toDouble() / 1000.0 }

        repeat(ids.size) {
            val pick = WallpaperShuffler.pickNext(state, last, random)!!
            if (pick.cycleReset) {
                state = state.map { it.copy(shownInCycle = false) }
            }
            state = state.map {
                if (it.wallpaperId == pick.wallpaperId) it.copy(shownInCycle = true) else it
            }
            last = pick.wallpaperId
            seen.add(pick.wallpaperId)
        }

        assertEquals(ids.toSet(), seen.toSet())
        assertEquals(ids.size, seen.size)
    }
}
