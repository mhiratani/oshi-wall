package com.hilamalu.oshiwall.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A scheduled wallpaper change. The wallpapers assigned to a schedule are stored
 * in the [ScheduleWallpaper] join table (many-to-many): a schedule may reference
 * one wallpaper (fixed) or several (shuffled on each fire).
 */
@Entity(tableName = "schedules")
data class Schedule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val hour: Int,
    val minute: Int,
    /**
     * Bitmask representing selected days of the week.
     * Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64.
     * 0 means "every day" — the alarm fires at the specified time and
     * reschedules itself for the next day after each execution.
     */
    val daysOfWeek: Int,
    val wallpaperTarget: Int = 2, // 0=home, 1=lock, 2=both (see WallpaperTarget enum)
    /**
     * How this schedule fires. 0=TIME (AlarmManager), 1=SCREEN_OFF (handled by
     * the resident foreground service). See [TriggerType]. For SCREEN_OFF,
     * [hour]/[minute]/[daysOfWeek] are unused.
     */
    val triggerType: Int = 0,
    val isEnabled: Boolean = true,
    /**
     * Id of the wallpaper most recently applied by this schedule. Used to show a
     * representative thumbnail in the list and to avoid repeating the same
     * wallpaper across a shuffle-cycle boundary. May reference a deleted
     * wallpaper, so callers must treat a missing lookup gracefully.
     */
    val lastWallpaperId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object
}
