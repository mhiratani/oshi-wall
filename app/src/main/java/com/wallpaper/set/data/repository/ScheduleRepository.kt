package com.hilamalu.oshiwall.data.repository

import com.hilamalu.oshiwall.data.db.ScheduleDao
import com.hilamalu.oshiwall.data.db.ScheduleWallpaperDao
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import kotlinx.coroutines.flow.Flow

class ScheduleRepository(
    private val scheduleDao: ScheduleDao,
    private val scheduleWallpaperDao: ScheduleWallpaperDao
) {
    val allSchedules: Flow<List<Schedule>> = scheduleDao.getAll()

    val allScheduleWallpapers: Flow<List<ScheduleWallpaper>> = scheduleWallpaperDao.getAll()

    suspend fun getById(id: Long): Schedule? = scheduleDao.getById(id)

    suspend fun getEnabledSchedules(): List<Schedule> = scheduleDao.getEnabledSchedules()

    suspend fun getEnabledByTriggerType(triggerType: Int): List<Schedule> =
        scheduleDao.getEnabledByTriggerType(triggerType)

    suspend fun insert(schedule: Schedule): Long = scheduleDao.insert(schedule)

    suspend fun update(schedule: Schedule) = scheduleDao.update(schedule)

    suspend fun delete(schedule: Schedule) = scheduleDao.delete(schedule)

    suspend fun deleteById(id: Long) = scheduleDao.deleteById(id)

    suspend fun setEnabled(id: Long, enabled: Boolean) = scheduleDao.setEnabled(id, enabled)

    // --- Schedule ↔ Wallpaper assignments (many-to-many) ---

    suspend fun getRefs(scheduleId: Long): List<ScheduleWallpaper> =
        scheduleWallpaperDao.getRefs(scheduleId)

    /** Replace the full set of wallpapers assigned to [scheduleId]. */
    suspend fun setWallpapersForSchedule(scheduleId: Long, wallpaperIds: Collection<Long>) {
        scheduleWallpaperDao.clearForSchedule(scheduleId)
        if (wallpaperIds.isNotEmpty()) {
            scheduleWallpaperDao.upsertAll(
                wallpaperIds.map { ScheduleWallpaper(scheduleId = scheduleId, wallpaperId = it) }
            )
        }
    }

    suspend fun resetCycle(scheduleId: Long) = scheduleWallpaperDao.resetCycle(scheduleId)

    suspend fun markShown(scheduleId: Long, wallpaperId: Long) =
        scheduleWallpaperDao.markShown(scheduleId, wallpaperId)

    suspend fun deleteRef(scheduleId: Long, wallpaperId: Long) =
        scheduleWallpaperDao.deleteRef(scheduleId, wallpaperId)
}
