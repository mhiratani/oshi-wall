package com.wallpaper.set.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.service.WallpaperScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // goAsync() to prevent process being killed before async work completes
            val pendingResult = goAsync()
            val app = context.applicationContext as SetWallpaperApp

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val enabledSchedules = app.scheduleRepository.getEnabledSchedules()
                    WallpaperScheduler.rescheduleAll(context, enabledSchedules)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
