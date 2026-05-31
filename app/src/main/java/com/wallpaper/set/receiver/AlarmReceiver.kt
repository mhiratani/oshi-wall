package com.wallpaper.set.receiver

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Log
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.WallpaperStorage
import com.wallpaper.set.data.model.WallpaperTarget
import com.wallpaper.set.service.WallpaperScheduler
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

                val wallpaper = app.wallpaperRepository.getById(schedule.wallpaperId) ?: return@launch

                try {
                    val wallpaperManager = WallpaperManager.getInstance(context)
                    val uri = WallpaperStorage.resolveUri(context, wallpaper.imageUri)

                    // Decode with downsampling to avoid OOM for large images
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        val options = BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                        BitmapFactory.decodeStream(inputStream, null, options)

                        // Calculate inSampleSize based on screen resolution
                        val dm = context.resources.displayMetrics
                        val targetWidth = dm.widthPixels
                        val targetHeight = dm.heightPixels
                        options.inSampleSize = calculateInSampleSize(options, targetWidth, targetHeight)
                        options.inJustDecodeBounds = false

                        // Re-open stream for actual decode
                        context.contentResolver.openInputStream(uri)?.use { decodeStream ->
                            BitmapFactory.decodeStream(decodeStream, null, options)
                        }
                    }

                    if (bitmap != null) {
                        val target = WallpaperTarget.fromValue(schedule.wallpaperTarget)
                        wallpaperManager.setBitmap(bitmap, null, true, target.flag)
                        bitmap.recycle()
                    }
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

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}
