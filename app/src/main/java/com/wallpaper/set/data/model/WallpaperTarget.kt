package com.wallpaper.set.data.model

import android.app.WallpaperManager

enum class WallpaperTarget(val value: Int, val label: String, val flag: Int) {
    HOME(0, "ホーム画面", WallpaperManager.FLAG_SYSTEM),
    LOCK(1, "ロック画面", WallpaperManager.FLAG_LOCK),
    BOTH(2, "両方", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK);

    companion object {
        /**
         * Convert a stored Int value back to a [WallpaperTarget].
         * Falls back to [BOTH] for unknown/out-of-range values (e.g. legacy or
         * corrupted DB rows) instead of throwing NoSuchElementException, which
         * would crash the UI composition / alarm receiver.
         */
        fun fromValue(value: Int): WallpaperTarget =
            entries.firstOrNull { it.value == value } ?: BOTH
    }
}
