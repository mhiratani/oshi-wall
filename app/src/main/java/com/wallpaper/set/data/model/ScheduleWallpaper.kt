package com.hilamalu.oshiwall.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Many-to-many join between a [Schedule] and the [Wallpaper]s assigned to it.
 *
 * A schedule may reference one or more wallpapers. When more than one wallpaper
 * is assigned, the alarm shuffles through them: [shownInCycle] tracks which
 * wallpapers have already been displayed in the current cycle so each one is
 * shown once before any repeats (see WallpaperShuffler).
 */
@Entity(
    tableName = "schedule_wallpapers",
    primaryKeys = ["scheduleId", "wallpaperId"],
    foreignKeys = [
        ForeignKey(
            entity = Schedule::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Wallpaper::class,
            parentColumns = ["id"],
            childColumns = ["wallpaperId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("scheduleId"), Index("wallpaperId")]
)
data class ScheduleWallpaper(
    val scheduleId: Long,
    val wallpaperId: Long,
    val shownInCycle: Boolean = false
) {
    companion object
}
