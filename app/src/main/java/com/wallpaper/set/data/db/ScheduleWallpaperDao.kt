package com.hilamalu.oshiwall.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleWallpaperDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(refs: List<ScheduleWallpaper>)

    @Query("SELECT * FROM schedule_wallpapers")
    fun getAll(): Flow<List<ScheduleWallpaper>>

    @Query("SELECT * FROM schedule_wallpapers")
    suspend fun getAllSnapshot(): List<ScheduleWallpaper>

    @Query("DELETE FROM schedule_wallpapers")
    suspend fun deleteAll()

    @Query("DELETE FROM schedule_wallpapers WHERE scheduleId = :scheduleId")
    suspend fun clearForSchedule(scheduleId: Long)

    @Query("SELECT * FROM schedule_wallpapers WHERE scheduleId = :scheduleId")
    suspend fun getRefs(scheduleId: Long): List<ScheduleWallpaper>

    @Query("DELETE FROM schedule_wallpapers WHERE scheduleId = :scheduleId AND wallpaperId = :wallpaperId")
    suspend fun deleteRef(scheduleId: Long, wallpaperId: Long)

    @Query("UPDATE schedule_wallpapers SET shownInCycle = 0 WHERE scheduleId = :scheduleId")
    suspend fun resetCycle(scheduleId: Long)

    @Query("UPDATE schedule_wallpapers SET shownInCycle = 1 WHERE scheduleId = :scheduleId AND wallpaperId = :wallpaperId")
    suspend fun markShown(scheduleId: Long, wallpaperId: Long)
}
