package com.wallpaper.set

import android.app.Application
import com.wallpaper.set.data.db.AppDatabase
import com.wallpaper.set.data.repository.ScheduleRepository
import com.wallpaper.set.data.repository.WallpaperRepository

class SetWallpaperApp : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val wallpaperRepository by lazy { WallpaperRepository(database.wallpaperDao()) }
    val scheduleRepository by lazy {
        ScheduleRepository(database.scheduleDao(), database.scheduleWallpaperDao())
    }
}
