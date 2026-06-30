package com.hilamalu.oshiwall.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType

/**
 * Starts/stops [ScreenWallpaperService] so it runs exactly when at least one
 * enabled screen-off schedule exists. Call [sync] after any change that could
 * affect that condition: saving/deleting/toggling a schedule, device boot, and
 * backup restore.
 */
object ScreenWallpaperServiceController {

    private const val TAG = "ScreenWpServiceCtrl"

    /**
     * Pure predicate: should the resident service be running for [schedules]?
     * True when any schedule is both enabled and of the screen-off trigger type.
     */
    fun shouldRun(schedules: List<Schedule>): Boolean =
        schedules.any { it.isEnabled && it.triggerType == TriggerType.SCREEN_OFF.value }

    /**
     * Reconcile the service's running state with the current schedules in the DB.
     * Safe to call from a foreground context (ViewModel) or a boot/restore flow.
     */
    suspend fun sync(context: Context) {
        val app = context.applicationContext as SetWallpaperApp
        val enabled = app.scheduleRepository.getEnabledSchedules()
        if (shouldRun(enabled)) start(context) else stop(context)
    }

    private fun start(context: Context) {
        try {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, ScreenWallpaperService::class.java)
            )
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException if invoked from a
            // disallowed background context; log instead of crashing the caller.
            Log.w(TAG, "Failed to start ScreenWallpaperService", e)
        }
    }

    private fun stop(context: Context) {
        runCatching {
            context.applicationContext.stopService(
                Intent(context.applicationContext, ScreenWallpaperService::class.java)
            )
        }.onFailure { Log.w(TAG, "Failed to stop ScreenWallpaperService", it) }
    }
}
