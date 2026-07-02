package com.hilamalu.oshiwall.service

import android.content.Context
import android.util.Log
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperApplier
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.data.model.WallpaperTarget
import kotlinx.coroutines.flow.first

/**
 * One-shot "shuffle now" logic shared by the quick-settings tile
 * ([ShuffleTileService]) and the home-screen widget: pick a random wallpaper
 * from *all* registered wallpapers and apply it to both home and lock screens.
 *
 * Deliberately independent from the schedule feature ([ScheduleWallpaperApplier]
 * / [WallpaperShuffler]): shuffle entry points work without any schedule and
 * draw from the full pool, so they stay useful for users who never create one.
 * The only memory kept is the last applied wallpaper id (in SharedPreferences),
 * used to avoid showing the same image twice in a row — a repeat would look
 * like the tap did nothing.
 *
 * Unlike [ScheduleWallpaperApplier], exceptions are caught here and reported as
 * [Result.FAILED]: both callers run outside a UI and must never crash the app,
 * and their only job on failure is to show lightweight feedback.
 */
object RandomWallpaperApplier {

    enum class Result { APPLIED, NO_WALLPAPERS, FAILED }

    private const val TAG = "RandomWallpaperApplier"
    private const val PREFS_NAME = "shuffle_prefs"
    private const val KEY_LAST_WALLPAPER_ID = "last_wallpaper_id"

    /** Caller is responsible for running this off the main thread. */
    suspend fun applyRandom(context: Context, app: SetWallpaperApp): Result {
        return try {
            val wallpapers = app.wallpaperRepository.allWallpapers.first()
            if (wallpapers.isEmpty()) return Result.NO_WALLPAPERS

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val wallpaper = pick(wallpapers, prefs.getLong(KEY_LAST_WALLPAPER_ID, -1L))

            val uri = WallpaperStorage.resolveUri(context, wallpaper.imageUri)
            if (WallpaperApplier.apply(context, uri, WallpaperTarget.BOTH.flag)) {
                prefs.edit().putLong(KEY_LAST_WALLPAPER_ID, wallpaper.id).apply()
                Result.APPLIED
            } else {
                Log.w(TAG, "Could not decode wallpaper ${wallpaper.id}")
                Result.FAILED
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply random wallpaper", e)
            Result.FAILED
        }
    }

    /**
     * Pick a random wallpaper, avoiding [lastWallpaperId] whenever an
     * alternative exists. [wallpapers] must not be empty.
     */
    fun pick(
        wallpapers: List<Wallpaper>,
        lastWallpaperId: Long,
        random: () -> Double = Math::random
    ): Wallpaper {
        val candidates = if (wallpapers.size > 1) {
            wallpapers.filter { it.id != lastWallpaperId }.ifEmpty { wallpapers }
        } else {
            wallpapers
        }
        val index = (random() * candidates.size).toInt().coerceIn(0, candidates.size - 1)
        return candidates[index]
    }
}
