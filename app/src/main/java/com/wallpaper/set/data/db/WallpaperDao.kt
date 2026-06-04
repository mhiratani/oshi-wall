package com.wallpaper.set.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.wallpaper.set.data.model.Wallpaper
import kotlinx.coroutines.flow.Flow

@Dao
interface WallpaperDao {
    @Query("SELECT * FROM wallpapers ORDER BY createdAt DESC")
    fun getAll(): Flow<List<Wallpaper>>

    @Query("SELECT * FROM wallpapers WHERE id = :id")
    suspend fun getById(id: Long): Wallpaper?

    @Query(
        "SELECT w.* FROM wallpapers w " +
            "INNER JOIN schedule_wallpapers sw ON w.id = sw.wallpaperId " +
            "WHERE sw.scheduleId = :scheduleId ORDER BY w.createdAt DESC"
    )
    suspend fun getForSchedule(scheduleId: Long): List<Wallpaper>

    @Insert
    suspend fun insert(wallpaper: Wallpaper): Long

    @Update
    suspend fun update(wallpaper: Wallpaper)

    @Delete
    suspend fun delete(wallpaper: Wallpaper)

    @Query("DELETE FROM wallpapers WHERE id = :id")
    suspend fun deleteById(id: Long)
}
