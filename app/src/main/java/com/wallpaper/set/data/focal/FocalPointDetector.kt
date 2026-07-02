package com.hilamalu.oshiwall.data.focal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 画像内の「見せたい場所」（注目点）を ML Kit で推定する。
 *
 * カスケード:
 *   1. 顔検出（実写向け。全顔のバウンディングボックスの外接矩形の中心）
 *   2. 被写体セグメンテーション（顔が出ないイラスト・物撮り向け。同じく外接矩形の中心）
 *   3. どちらも空なら [FocalResult.None]（呼び出し側はセンターを採用）
 *
 * どちらの検出器も unbundled（モデルは Play Services 側が保持・配信）なので、
 * 初回はモデル未ダウンロードで失敗しうる。その場合は [FocalResult.Unavailable] を
 * 返し、呼び出し側は永続化せず次回に再試行する。
 */
object FocalPointDetector {

    sealed interface FocalResult {
        /** 注目点の正規化座標 (0..1)。 */
        data class Found(val x: Float, val y: Float) : FocalResult

        /** 検出は実行できたが顔・被写体が見つからなかった（センター確定でよい）。 */
        data object None : FocalResult

        /** モデル未取得などで検出を実行できなかった（永続化せず後で再試行）。 */
        data object Unavailable : FocalResult
    }

    // 検出精度と速度のバランス上これ以上の解像度は不要。デコード時の長辺上限。
    private const val MAX_DETECT_DIMENSION = 1280

    // クライアントは初回使用時に生成してプロセス寿命で使い回す（生成コストが高い）。
    private val faceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.1f)
                .build()
        )
    }

    private val subjectSegmenter by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder()
                // マスクもビットマップも不要（各被写体のバウンディングボックスだけ使う）
                .enableMultipleSubjects(
                    SubjectSegmenterOptions.SubjectResultOptions.Builder().build()
                )
                .build()
        )
    }

    /** [file]（クロップ後 JPG）の注目点を推定する。 */
    suspend fun detect(file: File): FocalResult {
        val bitmap = decodeSampledBitmap(file) ?: return FocalResult.Unavailable
        try {
            val image = InputImage.fromBitmap(bitmap, 0)

            val faceBox = faceDetector.process(image).awaitResult()
                .map { it.boundingBox }
                .unionOrNull()
            if (faceBox != null) return faceBox.toFocal(bitmap)

            val subjectBox = subjectSegmenter.process(image).awaitResult()
                .subjects
                .map { Rect(it.startX, it.startY, it.startX + it.width, it.startY + it.height) }
                .unionOrNull()
            if (subjectBox != null) return subjectBox.toFocal(bitmap)

            return FocalResult.None
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // unbundled な ML Kit は Task の失敗だけでなく同期的にも例外を投げうる
            // （実例: InputImage.fromBitmap 内部の NPE）。全て検出不能として扱う。
            return FocalResult.Unavailable
        } finally {
            bitmap.recycle()
        }
    }

    /** 全ボックスの外接矩形。複数人の構図でも全員ができるだけ収まる中心を狙う。 */
    private fun List<Rect>.unionOrNull(): Rect? {
        if (isEmpty()) return null
        val union = Rect(first())
        drop(1).forEach { union.union(it) }
        return if (union.width() > 0 && union.height() > 0) union else null
    }

    private fun Rect.toFocal(bitmap: Bitmap): FocalResult.Found = FocalResult.Found(
        x = (exactCenterX() / bitmap.width).coerceIn(0f, 1f),
        y = (exactCenterY() / bitmap.height).coerceIn(0f, 1f)
    )

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }

    private fun decodeSampledBitmap(file: File): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        while (bounds.outWidth / inSampleSize > MAX_DETECT_DIMENSION ||
            bounds.outHeight / inSampleSize > MAX_DETECT_DIMENSION
        ) {
            inSampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return try {
            file.inputStream().use { BitmapFactory.decodeStream(it, null, options) }
        } catch (e: Exception) {
            null
        }
    }
}
