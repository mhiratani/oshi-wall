package com.hilamalu.oshiwall.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.model.TriggerType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Resident foreground service that listens for [Intent.ACTION_SCREEN_OFF] and
 * applies the next wallpaper for every enabled screen-off schedule.
 *
 * Why a foreground service: `ACTION_SCREEN_OFF` is not deliverable to a
 * manifest-declared receiver on API 26+, so it must be registered dynamically
 * from a living process. The service keeps that process alive and registers the
 * receiver in [onCreate]. It is started/stopped via
 * [ScreenWallpaperServiceController] whenever the set of enabled screen-off
 * schedules changes (save/delete/toggle/boot/restore).
 */
class ScreenWallpaperService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Serializes wallpaper applies: rapid screen off/on/off can deliver a second
    // SCREEN_OFF while the previous apply is still writing shuffle state
    // (lastWallpaperId/markShown), and applyNext is not transactional.
    private val applyMutex = Mutex()

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                applyForAllScreenOffSchedules()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Re-assert foreground state in case the system restarted us (START_STICKY
        // delivers a null intent).
        startForegroundNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
            .onFailure { Log.w(TAG, "unregisterReceiver failed", it) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun applyForAllScreenOffSchedules() {
        val app = applicationContext as SetWallpaperApp

        // onReceive() returns immediately after launching this coroutine, so without
        // a wake lock the CPU can suspend right after the screen turns off, pausing
        // the DB/bitmap/WallpaperManager work until the next time the device wakes
        // up (e.g. unlock). Acquiring here, synchronously while the broadcast is
        // still being delivered (not inside the coroutine), guarantees the lock is
        // held before the CPU gets a chance to suspend.
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$TAG:screenOffApply"
        )
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)

        val job = scope.launch {
            applyMutex.withLock {
                try {
                    val schedules =
                        app.scheduleRepository.getEnabledByTriggerType(TriggerType.SCREEN_OFF.value)
                    for (schedule in schedules) {
                        try {
                            ScheduleWallpaperApplier.applyNext(this@ScreenWallpaperService, app, schedule)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to apply wallpaper for schedule ${schedule.id}", e)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to process screen-off event", e)
                }
            }
        }
        // invokeOnCompletion (not finally) so the release also runs when
        // scope.cancel() from onDestroy kills the job before its body ever starts.
        // runCatching because the timed acquire can auto-release concurrently and
        // release() on an already-released lock throws.
        job.invokeOnCompletion {
            runCatching {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
            }
        }
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_screen_off),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.notification_screen_off_text)
                }
            )
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_screen_off_title))
            .setContentText(getString(R.string.notification_screen_off_text))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
    }

    companion object {
        private const val TAG = "ScreenWallpaperService"
        private const val CHANNEL_ID = "screen_off_wallpaper"
        private const val NOTIFICATION_ID = 1001
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
    }
}
