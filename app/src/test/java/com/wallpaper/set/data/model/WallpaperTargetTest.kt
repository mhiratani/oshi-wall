package com.hilamalu.oshiwall.data.model

import org.junit.Assert.assertEquals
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
}
