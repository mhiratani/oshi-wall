package com.wallpaper.set.ui.schedule

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.model.Schedule
import com.wallpaper.set.data.model.Wallpaper
import com.wallpaper.set.service.WallpaperScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduleWithWallpaper(
    val schedule: Schedule,
    val wallpaper: Wallpaper?
)

class ScheduleListViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SetWallpaperApp
    private val scheduleRepository = app.scheduleRepository
    private val wallpaperRepository = app.wallpaperRepository

    val schedulesWithWallpaper: StateFlow<List<ScheduleWithWallpaper>> =
        combine(
            scheduleRepository.allSchedules,
            wallpaperRepository.allWallpapers
        ) { schedules, wallpapers ->
            schedules.map { schedule ->
                ScheduleWithWallpaper(
                    schedule = schedule,
                    wallpaper = wallpapers.find { it.id == schedule.wallpaperId }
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
        }
    }

    fun deleteSchedule(schedule: Schedule) {
        viewModelScope.launch {
            WallpaperScheduler.cancelAlarm(getApplication(), schedule)
            scheduleRepository.delete(schedule)
        }
    }
}
