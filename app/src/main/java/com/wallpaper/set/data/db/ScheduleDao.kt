package com.hilamalu.oshiwall.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.hilamalu.oshiwall.data.model.Schedule
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules ORDER BY hour, minute")
    fun getAll(): Flow<List<Schedule>>

    @Query("SELECT * FROM schedules ORDER BY id")
    suspend fun getAllSnapshot(): List<Schedule>

    @Query("SELECT * FROM schedules WHERE id = :id")
    suspend fun getById(id: Long): Schedule?

    @Query("SELECT * FROM schedules WHERE isEnabled = 1")
    suspend fun getEnabledSchedules(): List<Schedule>

    @Query("SELECT * FROM schedules WHERE isEnabled = 1 AND triggerType = :triggerType")
    suspend fun getEnabledByTriggerType(triggerType: Int): List<Schedule>

    @Insert
    suspend fun insert(schedule: Schedule): Long

    /** Insert preserving the supplied [Schedule.id]. Used by restore-from-backup. */
    @Insert
    suspend fun insertWithId(schedule: Schedule): Long

    @Update
    suspend fun update(schedule: Schedule)

    @Delete
    suspend fun delete(schedule: Schedule)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM schedules")
    suspend fun deleteAll()

    @Query("UPDATE schedules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)
}
