package com.hilamalu.oshiwall.service

import com.hilamalu.oshiwall.data.model.Wallpaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomWallpaperApplierTest {

    private fun wallpapers(vararg ids: Long): List<Wallpaper> =
        ids.map { Wallpaper(id = it, title = "", imageUri = "wallpaper_$it.jpg") }

    @Test
    fun singleWallpaper_returnsItEvenWhenItWasLast() {
        val pool = wallpapers(10L)
        repeat(5) {
            assertEquals(10L, RandomWallpaperApplier.pick(pool, lastWallpaperId = 10L).id)
        }
    }

    @Test
    fun multipleWallpapers_neverRepeatsLast() {
        val pool = wallpapers(1L, 2L, 3L)
        // Sweep the random range so every candidate index is exercised.
        for (r in listOf(0.0, 0.3, 0.6, 0.99)) {
            val picked = RandomWallpaperApplier.pick(pool, lastWallpaperId = 2L, random = { r })
            assertTrue(picked.id != 2L)
        }
    }

    @Test
    fun unknownLastId_allWallpapersAreCandidates() {
        val pool = wallpapers(1L, 2L, 3L)
        val seen = mutableSetOf<Long>()
        for (r in listOf(0.0, 0.4, 0.99)) {
            seen.add(RandomWallpaperApplier.pick(pool, lastWallpaperId = -1L, random = { r }).id)
        }
        assertEquals(setOf(1L, 2L, 3L), seen)
    }

    @Test
    fun lastIdNotInPool_doesNotShrinkCandidates() {
        val pool = wallpapers(1L, 2L)
        val seen = mutableSetOf<Long>()
        for (r in listOf(0.0, 0.99)) {
            seen.add(RandomWallpaperApplier.pick(pool, lastWallpaperId = 99L, random = { r }).id)
        }
        assertEquals(setOf(1L, 2L), seen)
    }
}
