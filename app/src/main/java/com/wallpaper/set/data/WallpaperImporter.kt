package com.hilamalu.oshiwall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.hilamalu.oshiwall.data.model.CropData
import java.io.File
import java.io.FileOutputStream

/**
 * Photo Picker からのマルチセレクト取り込み用。1枚ずつ「元画像コピー＋デバイス
 * アスペクト比でのセンタークロップ JPG 生成＋正規化クロップ情報」の3点を作る。
 *
 * 単票のクロップ画面（[com.hilamalu.oshiwall.ui.wallpaper.ImageCropScreen]）と
 * 同じ性質の保存物（クロップ後 JPG は画面比率にクロップ済み）にすることで、
 * 壁紙適用時に左上基準で貼られても見た目がずれない。位置調整は取り込み後に
 * 編集画面の「クロップし直す」で非破壊に行える。
 */
object WallpaperImporter {

    /** 生成された壁紙の3点参照。 */
    data class Imported(
        val croppedUri: String,
        val originalUri: String?,
        val cropData: CropData
    )

    // Hardware canvas と同様の上限。巨大画像でも OOM しないよう長辺を抑える。
    private const val MAX_DECODE_DIMENSION = 4096

    /**
     * [source] を元画像として取り込み、[screenAspectRatio]（幅/高さ, 縦長なら<1）で
     * センタークロップした JPG を生成する。失敗時は null。
     */
    fun importWithCenterCrop(
        context: Context,
        source: Uri,
        screenAspectRatio: Float
    ): Imported? {
        // 1. 元画像を内部へコピー（as-is）
        val originalName = WallpaperStorage.importOriginal(context, source) ?: return null
        val originalFile = WallpaperStorage.resolveFile(context, originalName)

        // 2. コピーした元画像をサンプリングデコード
        val bitmap = decodeSampledBitmap(originalFile) ?: run {
            WallpaperStorage.deleteIfExists(context, originalName)
            return null
        }

        try {
            val bmpW = bitmap.width
            val bmpH = bitmap.height
            if (bmpW <= 0 || bmpH <= 0) {
                WallpaperStorage.deleteIfExists(context, originalName)
                return null
            }

            // 3. センタークロップ矩形（幅/高さ = screenAspectRatio）を求める
            val bmpAspect = bmpW.toFloat() / bmpH.toFloat()
            val cropW: Int
            val cropH: Int
            if (bmpAspect > screenAspectRatio) {
                // 画像が目標より横長 → 高さいっぱい、幅を絞る
                cropH = bmpH
                cropW = (cropH * screenAspectRatio).toInt().coerceIn(1, bmpW)
            } else {
                // 画像が目標より縦長 → 幅いっぱい、高さを絞る
                cropW = bmpW
                cropH = (cropW / screenAspectRatio).toInt().coerceIn(1, bmpH)
            }
            val left = ((bmpW - cropW) / 2).coerceIn(0, bmpW - cropW)
            val top = ((bmpH - cropH) / 2).coerceIn(0, bmpH - cropH)

            val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)

            // 4. クロップ後 JPG を保存
            val dir = WallpaperStorage.dir(context).apply { mkdirs() }
            var croppedFile = File(dir, WallpaperStorage.newFileName())
            var attempt = 1
            while (croppedFile.exists()) {
                croppedFile = File(dir, "wallpaper_${System.currentTimeMillis()}_${attempt++}.jpg")
            }
            FileOutputStream(croppedFile).use { out ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            cropped.recycle()

            // 5. 正規化クロップ情報（回転なし = 0）
            val cropData = CropData(
                rotation = 0,
                nLeft = left.toFloat() / bmpW,
                nTop = top.toFloat() / bmpH,
                nWidth = cropW.toFloat() / bmpW,
                nHeight = cropH.toFloat() / bmpH
            )

            return Imported(
                croppedUri = croppedFile.name,
                originalUri = originalName,
                cropData = cropData
            )
        } catch (e: Exception) {
            e.printStackTrace()
            WallpaperStorage.deleteIfExists(context, originalName)
            return null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun decodeSampledBitmap(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        while (bounds.outWidth / inSampleSize > MAX_DECODE_DIMENSION ||
            bounds.outHeight / inSampleSize > MAX_DECODE_DIMENSION
        ) {
            inSampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return file.inputStream().use { BitmapFactory.decodeStream(it, null, options) }
    }
}
