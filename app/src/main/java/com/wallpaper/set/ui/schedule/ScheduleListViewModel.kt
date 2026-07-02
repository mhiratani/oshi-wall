package com.hilamalu.oshiwall.ui.schedule

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.service.ScreenWallpaperServiceController
import com.hilamalu.oshiwall.service.WallpaperScheduler
import com.hilamalu.oshiwall.ui.common.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduleWithWallpaper(
    val schedule: Schedule,
    /** Representative wallpaper for the thumbnail (last applied, else first in pool). */
    val wallpaper: Wallpaper?,
    /** Number of wallpapers assigned to the schedule. >1 means shuffle. */
    val wallpaperCount: Int
)

class ScheduleListViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SetWallpaperApp
    private val scheduleRepository = app.scheduleRepository
    private val wallpaperRepository = app.wallpaperRepository

    val schedulesWithWallpaper: StateFlow<List<ScheduleWithWallpaper>> =
        combine(
            scheduleRepository.allSchedules,
            wallpaperRepository.allWallpapers,
            scheduleRepository.allScheduleWallpapers
        ) { schedules, wallpapers, refs ->
            val refsBySchedule = refs.groupBy { it.scheduleId }
            schedules.map { schedule ->
                val assignedIds = refsBySchedule[schedule.id].orEmpty().map { it.wallpaperId }
                // Prefer the last applied wallpaper for the thumbnail, else the
                // first one still assigned to the schedule.
                val representative = wallpapers.find { it.id == schedule.lastWallpaperId }
                    ?: assignedIds.firstNotNullOfOrNull { id -> wallpapers.find { it.id == id } }
                ScheduleWithWallpaper(
                    schedule = schedule,
                    wallpaper = representative,
                    wallpaperCount = assignedIds.size
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun toggleEnabled(schedule: Schedule) {
        viewModelScope.launch {
            val newEnabled = !schedule.isEnabled
            scheduleRepository.setEnabled(schedule.id, newEnabled)

            val updatedSchedule = schedule.copy(isEnabled = newEnabled)
            if (newEnabled) {
                WallpaperScheduler.scheduleAlarm(getApplication(), updatedSchedule)
            } else {
                WallpaperScheduler.cancelAlarm(getApplication(), updatedSchedule)
            }

            // Only one screen-off schedule may be active per surface: enabling
            // one turns off any overlapping ones (their switch flips visibly in
            // the list; the toast explains why).
            if (newEnabled && schedule.triggerType == TriggerType.SCREEN_OFF.value) {
                val disabled = scheduleRepository.disableConflictingScreenOffSchedules(
                    excludeId = schedule.id,
                    wallpaperTarget = schedule.wallpaperTarget
                )
                if (disabled > 0) {
                    val message = UiMessage(
                        R.string.message_screen_off_conflict_disabled,
                        listOf(disabled)
                    )
                    Toast.makeText(
                        getApplication(),
                        message.asString(getApplication()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            // Start/stop the screen-off service if a screen-off schedule was toggled.
            ScreenWallpaperServiceController.sync(getApplication())
        }
    }

    fun deleteSchedule(schedule: Schedule) {
        viewModelScope.launch {
            WallpaperScheduler.cancelAlarm(getApplication(), schedule)
            scheduleRepository.delete(schedule)
            ScreenWallpaperServiceController.sync(getApplication())
        }
    }
}
