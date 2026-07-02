package com.hilamalu.oshiwall.data.repository

import com.hilamalu.oshiwall.data.db.ScheduleDao
import com.hilamalu.oshiwall.data.db.ScheduleWallpaperDao
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.ScheduleWallpaper
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.data.model.WallpaperTarget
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

    /**
     * Enforce that at most one screen-off schedule is enabled per wallpaper
     * surface: disable every enabled screen-off schedule (except [excludeId])
     * whose target overlaps [wallpaperTarget]. Screen-off schedules have no
     * alarms, so a DB flag flip is all that is needed. Returns how many were
     * disabled so callers can notify the user.
     */
    suspend fun disableConflictingScreenOffSchedules(excludeId: Long, wallpaperTarget: Int): Int {
        val conflicts = scheduleDao.getEnabledByTriggerType(TriggerType.SCREEN_OFF.value)
            .filter { it.id != excludeId && WallpaperTarget.overlaps(it.wallpaperTarget, wallpaperTarget) }
        conflicts.forEach { scheduleDao.setEnabled(it.id, false) }
        return conflicts.size
    }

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
