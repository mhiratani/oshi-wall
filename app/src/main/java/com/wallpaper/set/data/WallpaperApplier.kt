package com.hilamalu.oshiwall.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri

/**
 * Shared logic for decoding an image (with downsampling to avoid OOM on large
 * files) and applying it as the system wallpaper. Used by both the scheduled
 * [com.hilamalu.oshiwall.receiver.AlarmReceiver] and the "set now" action in the UI.
 */
object WallpaperApplier {

    /**
     * Decode the image at [uri] and set it as wallpaper for [targetFlag]
     * (see [WallpaperManager.FLAG_SYSTEM]/[WallpaperManager.FLAG_LOCK]).
     *
     * @return true if the wallpaper was applied, false if the image could not
     *   be decoded. Exceptions from [WallpaperManager] are propagated to the
     *   caller, which decides how to surface them.
     */
    fun apply(context: Context, uri: Uri, targetFlag: Int): Boolean {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { inputStream ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(inputStream, null, options)

            val dm = context.resources.displayMetrics
            options.inSampleSize = calculateInSampleSize(options, dm.widthPixels, dm.heightPixels)
            options.inJustDecodeBounds = false

            // Re-open the stream for the actual decode.
            context.contentResolver.openInputStream(uri)?.use { decodeStream ->
                BitmapFactory.decodeStream(decodeStream, null, options)
            }
        } ?: return false

        WallpaperManager.getInstance(context).setBitmap(bitmap, null, true, targetFlag)
        bitmap.recycle()
        return true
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
