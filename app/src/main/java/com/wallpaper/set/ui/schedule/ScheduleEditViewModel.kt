package com.hilamalu.oshiwall.ui.schedule

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.model.DayOfWeek
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.service.ScreenWallpaperServiceController
import com.hilamalu.oshiwall.service.WallpaperScheduler
import com.hilamalu.oshiwall.ui.common.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduleEditUiState(
    val id: Long = 0,
    val hour: Int = 7,
    val minute: Int = 0,
    val selectedDays: Set<DayOfWeek> = emptySet(),
    val selectedWallpaperIds: Set<Long> = emptySet(),
    val wallpaperTarget: Int = 2, // 0=home, 1=lock, 2=both
    val triggerType: Int = 0, // 0=TIME, 1=SCREEN_OFF (see TriggerType)
    val isLoading: Boolean = false,
    val isSaved: Boolean = false,
    val needsExactAlarmPermission: Boolean = false,
    /**
     * Error message to surface to the user. Stored as [UiMessage] so the
     * Composable layer can resolve the string in the active locale.
     */
    val errorMessage: UiMessage? = null
)

class ScheduleEditViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SetWallpaperApp
    private val scheduleRepository = app.scheduleRepository
    private val wallpaperRepository = app.wallpaperRepository

    private val _uiState = MutableStateFlow(ScheduleEditUiState())
    val uiState: StateFlow<ScheduleEditUiState> = _uiState.asStateFlow()

    val wallpapers: StateFlow<List<Wallpaper>> = wallpaperRepository.allWallpapers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun loadSchedule(id: Long) {
        if (id <= 0) return
        viewModelScope.launch {
            try {
                val schedule = scheduleRepository.getById(id)
                if (schedule != null) {
                    val assignedIds = scheduleRepository.getRefs(id)
                        .map { it.wallpaperId }
                        .toSet()
                    _uiState.value = ScheduleEditUiState(
                        id = schedule.id,
                        hour = schedule.hour,
                        minute = schedule.minute,
                        selectedDays = DayOfWeek.fromBitmask(schedule.daysOfWeek),
                        selectedWallpaperIds = assignedIds,
                        wallpaperTarget = schedule.wallpaperTarget,
                        triggerType = schedule.triggerType
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = _uiState.value.copy(
                    errorMessage = UiMessage(R.string.message_schedule_load_failed)
                )
            }
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun updateHour(hour: Int) {
        _uiState.value = _uiState.value.copy(hour = hour)
    }

    fun updateMinute(minute: Int) {
        _uiState.value = _uiState.value.copy(minute = minute)
    }

    fun toggleDay(day: DayOfWeek) {
        val currentDays = _uiState.value.selectedDays.toMutableSet()
        if (currentDays.contains(day)) {
            currentDays.remove(day)
        } else {
            currentDays.add(day)
        }
        _uiState.value = _uiState.value.copy(selectedDays = currentDays)
    }

    fun toggleWallpaper(id: Long) {
        val current = _uiState.value.selectedWallpaperIds.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
        } else {
            current.add(id)
        }
        _uiState.value = _uiState.value.copy(selectedWallpaperIds = current)
    }

    fun updateWallpaperTarget(target: Int) {
        _uiState.value = _uiState.value.copy(wallpaperTarget = target)
    }

    /**
     * Set the trigger type for a NEW schedule (chosen in the add dialog and
     * passed via navigation). Ignored once a schedule has been loaded for editing
     * so we never override the persisted type.
     */
    fun initTriggerType(triggerType: Int) {
        if (_uiState.value.id == 0L) {
            _uiState.value = _uiState.value.copy(triggerType = triggerType)
        }
    }

    /**
     * 壁紙一覧の複数選択から「切替タイミングを追加」した場合に、選んでいた
     * 壁紙をあらかじめ選択済みにする。NEWスケジュールのときのみ有効。
     */
    fun initSelectedWallpaperIds(ids: Set<Long>) {
        if (_uiState.value.id == 0L && ids.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(selectedWallpaperIds = ids)
        }
    }

    fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getApplication<Application>()
                .getSystemService(Context.ALARM_SERVICE) as AlarmManager
            return alarmManager.canScheduleExactAlarms()
        }
        return true
    }

    fun dismissPermissionDialog() {
        _uiState.value = _uiState.value.copy(needsExactAlarmPermission = false)
    }

    fun save() {
        val state = _uiState.value
        if (state.selectedWallpaperIds.isEmpty()) return

        // Time-based schedules require exact-alarm permission; screen-off
        // schedules are driven by the resident service and do not.
        val isTimeTrigger = state.triggerType == TriggerType.TIME.value
        if (isTimeTrigger && !canScheduleExactAlarms()) {
            _uiState.value = _uiState.value.copy(needsExactAlarmPermission = true)
            return
        }

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true, errorMessage = null)
            try {
                val schedule = Schedule(
                    id = state.id,
                    hour = state.hour,
                    minute = state.minute,
                    daysOfWeek = DayOfWeek.toBitmask(state.selectedDays),
                    wallpaperTarget = state.wallpaperTarget,
                    triggerType = state.triggerType,
                    isEnabled = true
                )

                val savedId: Long
                if (state.id == 0L) {
                    savedId = scheduleRepository.insert(schedule)
                    scheduleRepository.setWallpapersForSchedule(savedId, state.selectedWallpaperIds)
                    // No-op for screen-off schedules (guarded inside scheduleAlarm).
                    WallpaperScheduler.scheduleAlarm(
                        getApplication(),
                        schedule.copy(id = savedId)
                    )
                } else {
                    savedId = state.id
                    // Cancel old alarm before update (the old type may differ).
                    val oldSchedule = scheduleRepository.getById(state.id)
                    if (oldSchedule != null) {
                        WallpaperScheduler.cancelAlarm(getApplication(), oldSchedule)
                    }
                    // Preserve lastWallpaperId across edits.
                    scheduleRepository.update(
                        schedule.copy(lastWallpaperId = oldSchedule?.lastWallpaperId)
                    )
                    scheduleRepository.setWallpapersForSchedule(state.id, state.selectedWallpaperIds)
                    WallpaperScheduler.scheduleAlarm(getApplication(), schedule)
                }

                // Only one screen-off schedule may be active per surface: saving
                // one (always enabled) disables any overlapping ones. Toast, not
                // snackbar, because isSaved immediately navigates away.
                if (state.triggerType == TriggerType.SCREEN_OFF.value) {
                    val disabled = scheduleRepository.disableConflictingScreenOffSchedules(
                        excludeId = savedId,
                        wallpaperTarget = state.wallpaperTarget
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

                // Reconcile the screen-off foreground service (starts it when a
                // screen-off schedule now exists, stops it when none remain).
                ScreenWallpaperServiceController.sync(getApplication())

                _uiState.value = _uiState.value.copy(isLoading = false, isSaved = true)
            } catch (e: Exception) {
                // DB write or alarm scheduling failed; keep the user on screen
                // with an error instead of crashing the app process.
                e.printStackTrace()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = UiMessage(R.string.message_save_failed)
                )
            }
        }
    }

    fun delete() {
        val state = _uiState.value
        if (state.id == 0L) return

        viewModelScope.launch {
            try {
                val schedule = scheduleRepository.getById(state.id)
                if (schedule != null) {
                    WallpaperScheduler.cancelAlarm(getApplication(), schedule)
                    scheduleRepository.delete(schedule)
                }
                // Stop the service if that was the last screen-off schedule.
                ScreenWallpaperServiceController.sync(getApplication())
                _uiState.value = _uiState.value.copy(isSaved = true)
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = _uiState.value.copy(
                    errorMessage = UiMessage(R.string.message_delete_failed)
                )
            }
        }
    }
}
