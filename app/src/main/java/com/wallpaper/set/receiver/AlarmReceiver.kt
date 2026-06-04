package com.wallpaper.set.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.WallpaperApplier
import com.wallpaper.set.data.WallpaperStorage
import com.wallpaper.set.data.model.Schedule
import com.wallpaper.set.data.model.WallpaperTarget
import com.wallpaper.set.service.WallpaperScheduler
import com.wallpaper.set.service.WallpaperShuffler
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
                    applyNextWallpaper(context, app, schedule)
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

    /**
     * Pick the next wallpaper from the schedule's pool (shuffled when more than
     * one is assigned), apply it, and persist the shuffle state.
     */
    private suspend fun applyNextWallpaper(
        context: Context,
        app: SetWallpaperApp,
        schedule: Schedule
    ) {
        val scheduleId = schedule.id
        val refs = app.scheduleRepository.getRefs(scheduleId)
        val pick = WallpaperShuffler.pickNext(refs, schedule.lastWallpaperId)
        if (pick == null) {
            Log.w(TAG, "No wallpapers assigned to schedule $scheduleId; skipping")
            return
        }

        if (pick.cycleReset) {
            app.scheduleRepository.resetCycle(scheduleId)
        }

        val wallpaper = app.wallpaperRepository.getById(pick.wallpaperId)
        if (wallpaper == null) {
            // Pool references a wallpaper that no longer exists; clean it up so it
            // is not picked again.
            Log.w(TAG, "Wallpaper ${pick.wallpaperId} missing for schedule $scheduleId; removing ref")
            app.scheduleRepository.deleteRef(scheduleId, pick.wallpaperId)
            return
        }

        val uri = WallpaperStorage.resolveUri(context, wallpaper.imageUri)
        val target = WallpaperTarget.fromValue(schedule.wallpaperTarget)
        val applied = WallpaperApplier.apply(context, uri, target.flag)

        if (applied) {
            app.scheduleRepository.markShown(scheduleId, pick.wallpaperId)
            app.scheduleRepository.update(schedule.copy(lastWallpaperId = pick.wallpaperId))
        }
    }
}
