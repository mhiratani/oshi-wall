package com.hilamalu.oshiwall.data

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Single source of truth for where wallpaper image files live and how stored
 * references are resolved.
 *
 * Image bytes are kept in `filesDir/wallpapers`. The database stores only the
 * file *name* (relative), so records stay valid even if the absolute data-dir
 * path changes — e.g. after an Auto Backup restore onto a new device. Legacy
 * records that stored an absolute `file://` URI or path are still resolved, so
 * no destructive DB migration is required.
 */
object WallpaperStorage {
    const val DIR_NAME = "wallpapers"

    /** The directory holding cropped wallpaper JPEGs. */
    fun dir(context: Context): File = File(context.filesDir, DIR_NAME)

    /** Generate a new unique file name for a freshly cropped wallpaper. */
    fun newFileName(): String = "wallpaper_${System.currentTimeMillis()}.jpg"

    /**
     * Resolve a stored reference to its backing [File].
     * Accepts a relative file name (current format) or a legacy absolute
     * `file://` URI / path (older records) by taking the last path segment.
     */
    fun resolveFile(context: Context, stored: String): File {
        val name = if (stored.startsWith("file://") || stored.startsWith("/")) {
            stored.substringAfterLast('/')
        } else {
            stored
        }
        return File(dir(context), name)
    }

    /** Resolve a stored reference to a loadable `file://` [Uri] (for Coil / decode). */
    fun resolveUri(context: Context, stored: String): Uri =
        Uri.fromFile(resolveFile(context, stored))

    /** Delete the backing file for a stored reference, ignoring errors. */
    fun deleteIfExists(context: Context, stored: String) {
        try {
            val file = resolveFile(context, stored)
            if (file.exists() && file.parentFile?.name == DIR_NAME) {
                file.delete()
            }
        } catch (_: Exception) {
            // Ignore deletion errors
        }
    }
}
