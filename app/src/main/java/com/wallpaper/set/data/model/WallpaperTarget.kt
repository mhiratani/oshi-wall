package com.wallpaper.set.data.model

import android.app.WallpaperManager

enum class WallpaperTarget(val value: Int, val label: String, val flag: Int) {
    HOME(0, "ホーム画面", WallpaperManager.FLAG_SYSTEM),
    LOCK(1, "ロック画面", WallpaperManager.FLAG_LOCK),
    BOTH(2, "両方", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK);

    companion object {
        fun fromValue(value: Int): WallpaperTarget = entries.first { it.value == value }
    }
}
