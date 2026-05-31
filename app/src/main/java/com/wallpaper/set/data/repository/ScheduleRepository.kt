package com.wallpaper.set.data.repository

import com.wallpaper.set.data.db.ScheduleDao
import com.wallpaper.set.data.model.Schedule
import kotlinx.coroutines.flow.Flow

class ScheduleRepository(private val scheduleDao: ScheduleDao) {
    val allSchedules: Flow<List<Schedule>> = scheduleDao.getAll()

    suspend fun getById(id: Long): Schedule? = scheduleDao.getById(id)

    suspend fun getEnabledSchedules(): List<Schedule> = scheduleDao.getEnabledSchedules()

    suspend fun insert(schedule: Schedule): Long = scheduleDao.insert(schedule)

    suspend fun update(schedule: Schedule) = scheduleDao.update(schedule)

    suspend fun delete(schedule: Schedule) = scheduleDao.delete(schedule)

    suspend fun deleteById(id: Long) = scheduleDao.deleteById(id)

    suspend fun setEnabled(id: Long, enabled: Boolean) = scheduleDao.setEnabled(id, enabled)
}
