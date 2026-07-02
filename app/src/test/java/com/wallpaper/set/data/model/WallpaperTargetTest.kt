package com.hilamalu.oshiwall.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies that [WallpaperTarget.fromValue] never throws for unknown values,
 * which previously caused a NoSuchElementException crash during UI composition
 * and in the alarm receiver when a stored value was out of range.
 */
class WallpaperTargetTest {

    @Test
    fun fromValue_returnsMatchingEntryForKnownValues() {
        assertEquals(WallpaperTarget.HOME, WallpaperTarget.fromValue(0))
        assertEquals(WallpaperTarget.LOCK, WallpaperTarget.fromValue(1))
        assertEquals(WallpaperTarget.BOTH, WallpaperTarget.fromValue(2))
    }

    @Test
    fun fromValue_fallsBackToBothForUnknownValues() {
        assertEquals(WallpaperTarget.BOTH, WallpaperTarget.fromValue(-1))
        assertEquals(WallpaperTarget.BOTH, WallpaperTarget.fromValue(3))
        assertEquals(WallpaperTarget.BOTH, WallpaperTarget.fromValue(999))
        assertEquals(WallpaperTarget.BOTH, WallpaperTarget.fromValue(Int.MIN_VALUE))
    }

    // overlaps() drives which screen-off schedules are auto-disabled when
    // another one is enabled for the same surface.

    @Test
    fun overlaps_homeVsLock_false() {
        assertFalse(WallpaperTarget.overlaps(WallpaperTarget.HOME.value, WallpaperTarget.LOCK.value))
        assertFalse(WallpaperTarget.overlaps(WallpaperTarget.LOCK.value, WallpaperTarget.HOME.value))
    }

    @Test
    fun overlaps_sameTarget_true() {
        for (target in WallpaperTarget.entries) {
            assertTrue(WallpaperTarget.overlaps(target.value, target.value))
        }
    }

    @Test
    fun overlaps_bothVsAnything_true() {
        for (target in WallpaperTarget.entries) {
            assertTrue(WallpaperTarget.overlaps(WallpaperTarget.BOTH.value, target.value))
            assertTrue(WallpaperTarget.overlaps(target.value, WallpaperTarget.BOTH.value))
        }
    }

    @Test
    fun overlaps_unknownValueFallsBackToBoth_true() {
        assertTrue(WallpaperTarget.overlaps(99, WallpaperTarget.HOME.value))
        assertTrue(WallpaperTarget.overlaps(WallpaperTarget.LOCK.value, -1))
    }
}
