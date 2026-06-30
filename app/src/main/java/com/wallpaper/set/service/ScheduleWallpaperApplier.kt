package com.hilamalu.oshiwall.service

import android.content.Context
import android.util.Log
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperApplier
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.WallpaperTarget

/**
 * Picks the next wallpaper from a schedule's pool (shuffled when more than one is
 * assigned), applies it, and persists the shuffle state.
 *
 * Shared by the time-based [com.hilamalu.oshiwall.receiver.AlarmReceiver] and the
 * screen-off [ScreenWallpaperService] so both paths behave identically. The
 * caller is responsible for running this off the main thread (it performs DB and
 * bitmap I/O) and for catching exceptions.
 */
object ScheduleWallpaperApplier {

    private const val TAG = "ScheduleWallpaperApplier"

    /**
     * @return true if a wallpaper was applied, false if the schedule had no
     *   usable wallpaper (empty pool or the picked wallpaper no longer exists).
     */
    suspend fun applyNext(context: Context, app: SetWallpaperApp, schedule: Schedule): Boolean {
        val scheduleId = schedule.id
        val refs = app.scheduleRepository.getRefs(scheduleId)
        val pick = WallpaperShuffler.pickNext(refs, schedule.lastWallpaperId)
        if (pick == null) {
            Log.w(TAG, "No wallpapers assigned to schedule $scheduleId; skipping")
            return false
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
            return false
        }

        val uri = WallpaperStorage.resolveUri(context, wallpaper.imageUri)
        val target = WallpaperTarget.fromValue(schedule.wallpaperTarget)
        val applied = WallpaperApplier.apply(context, uri, target.flag)

        if (applied) {
            app.scheduleRepository.markShown(scheduleId, pick.wallpaperId)
            app.scheduleRepository.update(schedule.copy(lastWallpaperId = pick.wallpaperId))
        }
        return applied
    }
}
