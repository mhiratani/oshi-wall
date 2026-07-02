package com.hilamalu.oshiwall.data.model

import android.app.WallpaperManager
import androidx.annotation.StringRes
import com.hilamalu.oshiwall.R

enum class WallpaperTarget(
    val value: Int,
    @StringRes val labelRes: Int,
    val flag: Int
) {
    HOME(0, R.string.wallpaper_target_home, WallpaperManager.FLAG_SYSTEM),
    LOCK(1, R.string.wallpaper_target_lock, WallpaperManager.FLAG_LOCK),
    BOTH(2, R.string.wallpaper_target_both, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK);

    companion object {
        /**
         * Convert a stored Int value back to a [WallpaperTarget].
         * Falls back to [BOTH] for unknown/out-of-range values (e.g. legacy or
         * corrupted DB rows) instead of throwing NoSuchElementException, which
         * would crash the UI composition / alarm receiver.
         */
        fun fromValue(value: Int): WallpaperTarget =
            entries.firstOrNull { it.value == value } ?: BOTH

        /**
         * Whether two stored target values share at least one surface
         * (HOME vs BOTH → true, HOME vs LOCK → false). Used to decide which
         * screen-off schedules conflict and must not be enabled together.
         */
        fun overlaps(a: Int, b: Int): Boolean =
            (fromValue(a).flag and fromValue(b).flag) != 0
    }
}
