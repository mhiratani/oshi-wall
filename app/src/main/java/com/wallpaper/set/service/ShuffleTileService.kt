package com.hilamalu.oshiwall.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Quick-settings tile that applies a random wallpaper via
 * [RandomWallpaperApplier] — an action button, not a toggle.
 *
 * State model: the tile stays [Tile.STATE_ACTIVE] (fully lit) whenever at
 * least one wallpaper is registered, because STATE_INACTIVE renders dimmed and
 * reads as "feature turned off". With no wallpapers it becomes
 * [Tile.STATE_UNAVAILABLE] instead of silently ignoring taps.
 *
 * Work is launched on [SetWallpaperApp.applicationScope] so the apply survives
 * this service being destroyed (the system unbinds tiles as soon as the shade
 * closes).
 */
class ShuffleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val app = application as SetWallpaperApp
        app.applicationScope.launch {
            val hasWallpapers = try {
                app.wallpaperRepository.allWallpapers.first().isNotEmpty()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to query wallpapers for tile state", e)
                true // Fail open: let the click path handle real errors.
            }
            setTileState(if (hasWallpapers) Tile.STATE_ACTIVE else Tile.STATE_UNAVAILABLE)
        }
    }

    override fun onClick() {
        super.onClick()
        // Ignore taps while a shuffle is already in flight (the flag is static
        // because the work outlives this service instance).
        if (!isShuffling.compareAndSet(false, true)) return
        val app = application as SetWallpaperApp
        app.applicationScope.launch {
            try {
                // Unlike the widget (where the wallpaper visibly changes behind
                // the tap), the shade covers the screen here, so success also
                // gets a toast — toasts render above the quick-settings panel.
                val messageRes = when (RandomWallpaperApplier.applyRandom(applicationContext, app)) {
                    RandomWallpaperApplier.Result.APPLIED -> R.string.message_wallpaper_set_success
                    RandomWallpaperApplier.Result.NO_WALLPAPERS -> R.string.message_shuffle_no_wallpapers
                    RandomWallpaperApplier.Result.FAILED -> R.string.message_shuffle_failed
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(app, messageRes, Toast.LENGTH_SHORT).show()
                }
            } finally {
                isShuffling.set(false)
            }
        }
    }

    private fun setTileState(state: Int) {
        // qsTile is null once the tile stops listening; dropping the update is
        // fine because onStartListening recomputes the state next time.
        val tile = qsTile ?: return
        tile.state = state
        tile.updateTile()
    }

    companion object {
        private const val TAG = "ShuffleTileService"
        private val isShuffling = AtomicBoolean(false)
    }
}
