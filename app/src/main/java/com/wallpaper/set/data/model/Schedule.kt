package com.wallpaper.set.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "schedules",
    foreignKeys = [
        ForeignKey(
            entity = Wallpaper::class,
            parentColumns = ["id"],
            childColumns = ["wallpaperId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("wallpaperId")]
)
data class Schedule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val wallpaperId: Long,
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
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
