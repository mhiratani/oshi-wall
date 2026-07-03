package com.hilamalu.oshiwall.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.hilamalu.oshiwall.data.model.Wallpaper
import kotlinx.coroutines.flow.Flow

@Dao
interface WallpaperDao {
    @Query("SELECT * FROM wallpapers ORDER BY createdAt DESC")
    fun getAll(): Flow<List<Wallpaper>>

    @Query("SELECT * FROM wallpapers ORDER BY id")
    suspend fun getAllSnapshot(): List<Wallpaper>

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

    /**
     * Insert preserving the supplied [Wallpaper.id]. Used by the
     * restore-from-backup flow where ids in the data file must be kept exactly
     * so that schedule_wallpapers references stay valid. The caller is
     * responsible for clearing existing rows first (see [deleteAll]).
     */
    @Insert
    suspend fun insertWithId(wallpaper: Wallpaper): Long

    @Update
    suspend fun update(wallpaper: Wallpaper)

    /**
     * バックフィルが計算した注目点を保存する。検出中に画像が差し替えられた行へ
     * 古い座標を書かないよう、`imageUri` が検出時と同じ場合のみ更新する。
     */
    @Query(
        "UPDATE wallpapers SET focalX = :focalX, focalY = :focalY " +
            "WHERE id = :id AND imageUri = :imageUri"
    )
    suspend fun updateFocalPoint(id: Long, imageUri: String, focalX: Float, focalY: Float)

    /** 複数選択削除用。Roomが単一トランザクションで一括削除する（1件のみも可）。 */
    @Delete
    suspend fun deleteMany(wallpapers: List<Wallpaper>)

    @Query("DELETE FROM wallpapers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM wallpapers")
    suspend fun deleteAll()
}
