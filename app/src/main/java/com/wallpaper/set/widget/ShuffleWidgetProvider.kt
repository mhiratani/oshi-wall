package com.hilamalu.oshiwall.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import android.widget.Toast
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.service.RandomWallpaperApplier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1x1 home-screen button that applies a random wallpaper via
 * [RandomWallpaperApplier] without opening the app.
 *
 * The click fires a broadcast back to this provider (an [AppWidgetProvider] is
 * a BroadcastReceiver), so no Activity is shown. Async handling follows the
 * [com.hilamalu.oshiwall.receiver.AlarmReceiver] pattern: goAsync() + a
 * process-lifetime coroutine, with the whole body guarded so a failure can
 * never crash the app from a home-screen tap.
 *
 * Feedback: success is silent — the wallpaper visibly changes right behind the
 * widget. Only "no wallpapers yet" and errors show a toast.
 */
class ShuffleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildViews(context))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_SHUFFLE) return

        // goAsync() to prevent process being killed before async work completes
        val pendingResult = goAsync()
        val app = context.applicationContext as SetWallpaperApp

        app.applicationScope.launch {
            try {
                val messageRes = when (RandomWallpaperApplier.applyRandom(app, app)) {
                    RandomWallpaperApplier.Result.APPLIED -> null
                    RandomWallpaperApplier.Result.NO_WALLPAPERS -> R.string.message_shuffle_no_wallpapers
                    RandomWallpaperApplier.Result.FAILED -> R.string.message_shuffle_failed
                }
                if (messageRes != null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(app, messageRes, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to handle widget shuffle tap", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildViews(context: Context): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_shuffle).apply {
            val intent = Intent(context, ShuffleWidgetProvider::class.java)
                .setAction(ACTION_SHUFFLE)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(R.id.widget_shuffle_root, pendingIntent)
        }

    companion object {
        private const val TAG = "ShuffleWidgetProvider"
        private const val ACTION_SHUFFLE = "com.hilamalu.oshiwall.action.WIDGET_SHUFFLE"
    }
}
