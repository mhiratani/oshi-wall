package com.hilamalu.oshiwall.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.service.ScreenWallpaperServiceController
import com.hilamalu.oshiwall.service.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // goAsync() to prevent process being killed before async work completes
            val pendingResult = goAsync()
            val app = context.applicationContext as SetWallpaperApp

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val enabledSchedules = app.scheduleRepository.getEnabledSchedules()
                    WallpaperScheduler.rescheduleAll(context, enabledSchedules)
                    // Restart the screen-off foreground service if needed.
                    // specialUse FGS may be started from a BOOT_COMPLETED receiver.
                    ScreenWallpaperServiceController.sync(context)
                } catch (e: Throwable) {
                    // An uncaught exception (DB error, etc.) would crash the
                    // app process during boot; log and finish gracefully.
                    Log.e(TAG, "Failed to reschedule alarms on boot", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
