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

    /**
     * Copy the image at [source] into the wallpaper directory and return the
     * stored reference (relative file name), or null when the copy fails.
     *
     * Used by the bulk import from the Photo Picker: picker uris are readable
     * only while the temporary grant lasts, so the bytes are copied immediately.
     * The bytes are copied as-is (no re-encode); decoding paths downsample on
     * read, so original size is not a problem.
     */
    fun importImage(context: Context, source: Uri): String? {
        return try {
            val dir = dir(context).apply { mkdirs() }
            // newFileName() is millisecond-based, so guard against collisions
            // when importing several images in a tight loop.
            var file = File(dir, newFileName())
            var attempt = 1
            while (file.exists()) {
                file = File(dir, "wallpaper_${System.currentTimeMillis()}_${attempt++}.jpg")
            }
            context.contentResolver.openInputStream(source)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            file.name
        } catch (e: Exception) {
            null
        }
    }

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
