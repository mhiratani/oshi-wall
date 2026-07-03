package com.hilamalu.oshiwall.data.repository

import com.hilamalu.oshiwall.data.db.WallpaperDao
import com.hilamalu.oshiwall.data.model.Wallpaper
import kotlinx.coroutines.flow.Flow

class WallpaperRepository(private val wallpaperDao: WallpaperDao) {
    val allWallpapers: Flow<List<Wallpaper>> = wallpaperDao.getAll()

    suspend fun getById(id: Long): Wallpaper? = wallpaperDao.getById(id)

    suspend fun getForSchedule(scheduleId: Long): List<Wallpaper> =
        wallpaperDao.getForSchedule(scheduleId)

    suspend fun insert(wallpaper: Wallpaper): Long = wallpaperDao.insert(wallpaper)

    suspend fun update(wallpaper: Wallpaper) = wallpaperDao.update(wallpaper)

    suspend fun deleteMany(wallpapers: List<Wallpaper>) = wallpaperDao.deleteMany(wallpapers)

    suspend fun deleteById(id: Long) = wallpaperDao.deleteById(id)
}
