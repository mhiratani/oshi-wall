package com.hilamalu.oshiwall.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.service.ScheduleWallpaperApplier
import com.hilamalu.oshiwall.service.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_DAY_BIT = "extra_day_bit"
        private const val TAG = "AlarmReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1)
        if (scheduleId == -1L) return

        // goAsync() to prevent process being killed before async work completes
        val pendingResult = goAsync()
        val app = context.applicationContext as SetWallpaperApp

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val schedule = app.scheduleRepository.getById(scheduleId) ?: return@launch
                if (!schedule.isEnabled) return@launch

                try {
                    ScheduleWallpaperApplier.applyNext(context, app, schedule)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to set wallpaper for schedule $scheduleId", e)
                }

                // Reschedule for next occurrence
                WallpaperScheduler.scheduleAlarm(context, schedule)
            } catch (e: Throwable) {
                // Guard the whole coroutine body: DB access (getById) or
                // scheduleAlarm may throw outside the inner try. An uncaught
                // exception here would crash the entire app process.
                Log.e(TAG, "Failed to process alarm for schedule $scheduleId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
