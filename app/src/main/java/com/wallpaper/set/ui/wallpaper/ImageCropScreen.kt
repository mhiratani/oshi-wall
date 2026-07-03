
package com.hilamalu.oshiwall.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.CropData
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * クロップ完了時に返す結果。3点保存（元画像＋クロップ座標＋クロップ後JPG）に対応。
 *
 * @param croppedUri クロップ後 JPG のファイル名（壁紙適用・サムネに使う）
 * @param originalUri 元画像のファイル名（非破壊の再クロップ用）。呼び出し側が
 *   事前に内部保存した元画像を引き継ぐため常に非 null。
 * @param cropData 元画像に対するクロップ矩形の正規化情報。
 */
data class CropResult(
    val croppedUri: String,
    val originalUri: String,
    val cropData: CropData
)


/**
 * フルスクリーンの Dialog として表示するクロップ画面。
 * 呼び出し元の画面に重ねる形だと NavGraph 側のボトムナビ
 * （壁紙/切替タイミング）が残って操作できてしまうため、モーダルにして
 * 背後への操作を遮断する。戻るボタン/外側タップはキャンセル扱い。
 *
 * 画像の取り込み（一時 URI → 内部コピー）は呼び出し側の責務。この画面は
 * 「既に内部保存済みの元画像」を受け取ってクロップし、クロップ後 JPG と
 * [CropData] を返すことだけに専念する。
 *
 * @param imageUri クロップ対象＝内部元画像の `file://` URI（文字列）。
 * @param originalUri その元画像のファイル名。結果 [CropResult.originalUri] に
 *   そのまま引き継ぐ（元画像は非破壊で温存される）。
 * @param initialCropData 前回のクロップ位置。デバイスのアスペクト比と一致する
 *   場合のみ初期表示に反映し、一致しなければ無視してセンター初期化する。
 */
@Composable
fun ImageCropScreen(
    imageUri: String,
    originalUri: String,
    initialCropData: CropData? = null,
    onCropComplete: (CropResult) -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ImageCropContent(
            imageUri = imageUri,
            originalUri = originalUri,
            initialCropData = initialCropData,
            onCropComplete = onCropComplete,
            onCancel = onCancel
        )
    }
}

@Composable
private fun ImageCropContent(
    imageUri: String,
    originalUri: String,
    initialCropData: CropData?,
    onCropComplete: (CropResult) -> Unit,
    onCancel: () -> Unit
) {

    val context = LocalContext.current

    // Get device screen aspect ratio (width / height)
    val screenAspectRatio = remember {
        getDeviceAspectRatio(context)
    }

    // Load bitmap, downsampled so it stays drawable on a hardware canvas
    val bitmap = remember(imageUri) {
        try {
            decodeSampledBitmap(context, Uri.parse(imageUri))
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    if (bitmap == null) {
        LaunchedEffect(Unit) { onCancel() }
        return
    }

    // Clean up the source bitmap when leaving the composable to prevent memory leak
    DisposableEffect(bitmap) {
        onDispose {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    // Rotation in 90deg increments (0, 90, 180, 270). 前回のクロップ情報があれば
    // その回転から開始する。
    var rotationDegrees by remember { mutableIntStateOf(initialCropData?.rotation ?: 0) }

    // 前回位置(initialCropData)の復元は初回の初期化時のみ行う。以降の回転操作後は
    // センター初期化に戻す。
    var cropDataConsumed by remember { mutableStateOf(false) }

    // Display bitmap reflects current rotation. When rotation == 0 we reuse the
    // source bitmap; otherwise we generate a rotated copy. The copy is recycled
    // when rotationDegrees changes (or when leaving the screen).
    val displayBitmap = remember(bitmap, rotationDegrees) {
        if (rotationDegrees % 360 == 0) {
            bitmap
        } else {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
    }

    // Recycle rotated copies when they are replaced. Don't recycle the source
    // bitmap here since it's owned by the outer DisposableEffect above.
    DisposableEffect(displayBitmap) {
        onDispose {
            if (displayBitmap !== bitmap && !displayBitmap.isRecycled) {
                displayBitmap.recycle()
            }
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    // ズーム下限 = fit（画像全体がクロップ枠に収まる倍率）。これ未満には引けない。
    var minScale by remember { mutableFloatStateOf(1f) }
    // 画像がクロップ枠を覆う倍率（cover）。ズーム上限の基準と余白判定に使う。
    var coverScale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var initialized by remember { mutableStateOf(false) }

    // 「引き」構図（余白あり）で完了が押されたとき、余白の塗り方を選ぶダイアログ。
    var showBgDialog by remember { mutableStateOf(false) }
    val initialFill = remember(initialCropData) { BackgroundFill.fromCropData(initialCropData) }

    // Calculate crop rect based on device aspect ratio
    val cropRect = remember(containerSize, screenAspectRatio) {
        if (containerSize.width == 0 || containerSize.height == 0) return@remember Rect.Zero

        val containerW = containerSize.width.toFloat()
        val containerH = containerSize.height.toFloat()

        val cropW: Float
        val cropH: Float
        if (containerW / containerH > screenAspectRatio) {
            cropH = containerH * 0.85f
            cropW = cropH * screenAspectRatio
        } else {
            cropW = containerW * 0.85f
            cropH = cropW / screenAspectRatio
        }

        val left = (containerW - cropW) / 2f
        val top = (containerH - cropH) / 2f
        Rect(left, top, left + cropW, top + cropH)
    }

    // Initialize scale and center image on crop rect.
    // Recalculate whenever containerSize, cropRect, or displayBitmap (rotation) changes.
    LaunchedEffect(cropRect, displayBitmap) {
        if (cropRect == Rect.Zero) return@LaunchedEffect
        if (containerSize.width == 0 || containerSize.height == 0) return@LaunchedEffect

        val bmpW = displayBitmap.width.toFloat()
        val bmpH = displayBitmap.height.toFloat()
        val cropW = cropRect.width
        val cropH = cropRect.height

        // 前回のクロップ位置を復元できるか判定する。回転が一致し、まだ復元していない
        // 状態で、かつ矩形のアスペクト比が現在のデバイス比率とほぼ一致する場合のみ
        // 厳密復元する（機種変で比率が変わった場合はセンター初期化にフォールバック）。
        val restore = initialCropData
        if (restore != null && !cropDataConsumed &&
            restore.rotation % 360 == rotationDegrees % 360 &&
            restore.nWidth > 0f && restore.nHeight > 0f
        ) {
            val cropAspect = restore.aspectRatio(bmpW.toInt(), bmpH.toInt())
            val rectAspect = cropW / cropH
            if (cropAspect > 0f && abs(cropAspect - rectAspect) / rectAspect < 0.02f) {
                // scale = cropRect幅 / (正規化幅 * bmp幅)
                val restoredScale = cropW / (restore.nWidth * bmpW)
                val srcLeft = restore.nLeft * bmpW
                val srcTop = restore.nTop * bmpH
                val restoredOffset = Offset(
                    cropRect.left - srcLeft * restoredScale,
                    cropRect.top - srcTop * restoredScale
                )
                // ズーム下限は fit（全体表示）。前回「引き」構図で保存していた
                // 場合（nWidth > 1 など）もそのまま復元できる。
                coverScale = computeCoverScale(bmpW, bmpH, cropW, cropH)
                minScale = computeFitScale(bmpW, bmpH, cropW, cropH)
                scale = restoredScale.coerceIn(minScale, coverScale * MAX_ZOOM_FACTOR)

                offset = restoredOffset
                initialized = true
                cropDataConsumed = true
                return@LaunchedEffect
            }
        }

        // 初期表示は従来どおり cover（枠を覆う構図）。ピンチインで fit まで
        // 「引き」構図を作れる。
        val newScale = computeCoverScale(bmpW, bmpH, cropW, cropH)

        val newOffset = Offset(
            cropRect.center.x - bmpW * newScale / 2f,
            cropRect.center.y - bmpH * newScale / 2f
        )

        coverScale = newScale
        minScale = computeFitScale(bmpW, bmpH, cropW, cropH)
        scale = newScale
        offset = newOffset
        initialized = true
        cropDataConsumed = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Image + gesture area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it }
                .pointerInput(minScale, coverScale, displayBitmap) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(
                            minScale,
                            coverScale * MAX_ZOOM_FACTOR
                        )

                        val imgW = displayBitmap.width * newScale
                        val imgH = displayBitmap.height * newScale

                        var newOffsetX = offset.x + pan.x
                        var newOffsetY = offset.y + pan.y

                        // Constrain so image always covers the crop rect.
                        // Guard against floating-point precision issues where
                        // imgW/imgH may be marginally smaller than cropRect's
                        // size at minimum scale, which would produce an
                        // invalid (min > max) range for coerceIn.
                        if (cropRect != Rect.Zero) {
                            if (imgW >= cropRect.width) {
                                newOffsetX = newOffsetX.coerceIn(
                                    cropRect.right - imgW,
                                    cropRect.left
                                )
                            } else {
                                // Image narrower than crop rect (margins/"引き"):
                                // let the user freely position it within the
                                // frame instead of forcing it to stay centered.
                                newOffsetX = newOffsetX.coerceIn(
                                    cropRect.left,
                                    cropRect.right - imgW
                                )
                            }
                            if (imgH >= cropRect.height) {
                                newOffsetY = newOffsetY.coerceIn(
                                    cropRect.bottom - imgH,
                                    cropRect.top
                                )
                            } else {
                                // Image shorter than crop rect (margins/"引き"):
                                // let the user freely position it within the
                                // frame instead of forcing it to stay centered.
                                newOffsetY = newOffsetY.coerceIn(
                                    cropRect.top,
                                    cropRect.bottom - imgH
                                )
                            }
                        }

                        scale = newScale
                        offset = Offset(newOffsetX, newOffsetY)
                    }
                }
        ) {
            // Draw the image
            val imageBitmap = remember(displayBitmap) { displayBitmap.asImageBitmap() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt()),
                    dstSize = IntSize(
                        (displayBitmap.width * scale).roundToInt(),
                        (displayBitmap.height * scale).roundToInt()
                    )
                )
            }

            // Draw overlay (dim area outside crop rect) + crop border
            if (cropRect != Rect.Zero) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fullPath = Path().apply {
                        addRect(Rect(0f, 0f, size.width, size.height))
                    }
                    val cropPath = Path().apply {
                        addRect(cropRect)
                    }
                    val overlayPath = Path().apply {
                        op(fullPath, cropPath, PathOperation.Difference)
                    }
                    drawPath(overlayPath, Color.Black.copy(alpha = 0.6f))

                    // Crop border
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(cropRect.left, cropRect.top),
                        size = Size(cropRect.width, cropRect.height),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Grid lines (rule of thirds)
                    val thirdW = cropRect.width / 3f
                    val thirdH = cropRect.height / 3f
                    for (i in 1..2) {
                        // Vertical lines
                        drawLine(
                            color = Color.White.copy(alpha = 0.4f),
                            start = Offset(cropRect.left + thirdW * i, cropRect.top),
                            end = Offset(cropRect.left + thirdW * i, cropRect.bottom),
                            strokeWidth = 1.dp.toPx()
                        )
                        // Horizontal lines
                        drawLine(
                            color = Color.White.copy(alpha = 0.4f),
                            start = Offset(cropRect.left, cropRect.top + thirdH * i),
                            end = Offset(cropRect.right, cropRect.top + thirdH * i),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }
        }

        // Bottom bar: cancel / rotate / confirm. ちょうどボトムナビがあった
        // 位置に確定・キャンセルを置き、誤タップでの画面遷移を防ぐ。
        // 完了は塗りつぶし・キャンセルは白枠の大きめボタンで主張を持たせる。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.6f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(R.string.image_crop_cancel),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            IconButton(
                onClick = {
                    rotationDegrees = (rotationDegrees + 90) % 360
                },
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = Color.White
                )
            ) {
                Icon(
                    Icons.Default.RotateRight,
                    contentDescription = stringResource(R.string.image_crop_rotate),
                    modifier = Modifier.size(28.dp)
                )
            }

            IconButton(
                onClick = {
                    // 位置・ズームを初期状態（センター・cover）へ戻す。回転は
                    // 回転ボタンで独立に操作できるため維持する。
                    if (cropRect != Rect.Zero) {
                        val bmpW = displayBitmap.width.toFloat()
                        val bmpH = displayBitmap.height.toFloat()
                        val newScale =
                            computeCoverScale(bmpW, bmpH, cropRect.width, cropRect.height)
                        coverScale = newScale
                        minScale = computeFitScale(bmpW, bmpH, cropRect.width, cropRect.height)
                        scale = newScale
                        offset = Offset(
                            cropRect.center.x - bmpW * newScale / 2f,
                            cropRect.center.y - bmpH * newScale / 2f
                        )
                    }
                },
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = Color.White
                )
            ) {
                Icon(
                    Icons.Default.FitScreen,
                    contentDescription = stringResource(R.string.image_crop_reset),
                    modifier = Modifier.size(28.dp)
                )
            }

                Button(
                onClick = {
                    // 画像がクロップ枠を覆っていない（=「引き」で余白がある）場合は
                    // 先に余白の塗り方を選ばせる。覆っていれば従来どおり即保存。
                    val imgW = displayBitmap.width * scale
                    val imgH = displayBitmap.height * scale
                    val hasMargins = imgW < cropRect.width - MARGIN_EPSILON ||
                        imgH < cropRect.height - MARGIN_EPSILON
                    if (hasMargins) {
                        showBgDialog = true
                    } else {
                        // ソースは常に内部保存済みの元画像。originalUri をそのまま結果に
                        // 引き継ぐ（元画像は非破壊で温存）。
                        val result = cropAndSave(
                            context, displayBitmap, scale, offset, cropRect,
                            rotationDegrees, originalUri, fill = null
                        )
                        if (result != null) {
                            onCropComplete(result)
                        } else {
                            onCancel()
                        }
                    }
                },

                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
            ) {
                Text(
                    text = stringResource(R.string.image_crop_done),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }

    // 余白の塗り方選択ダイアログ。確定でそのまま保存まで行う。
    if (showBgDialog && cropRect != Rect.Zero) {
        val imgW = displayBitmap.width * scale
        val imgH = displayBitmap.height * scale
        BackgroundFillDialog(
            bitmap = displayBitmap,
            imageOffsetInCrop = Offset(offset.x - cropRect.left, offset.y - cropRect.top),
            imageSize = Size(imgW, imgH),
            cropWidth = cropRect.width,
            cropHeight = cropRect.height,
            verticalMargins = imgH < cropRect.height - MARGIN_EPSILON,
            initialFill = initialFill,
            onConfirm = { fill ->
                showBgDialog = false
                val result = cropAndSave(
                    context, displayBitmap, scale, offset, cropRect,
                    rotationDegrees, originalUri, fill
                )
                if (result != null) {
                    onCropComplete(result)
                } else {
                    onCancel()
                }
            },
            onCancel = { showBgDialog = false }
        )
    }
}

/** cover 倍率に対する最大ズーム倍率。 */
private const val MAX_ZOOM_FACTOR = 5f

/** 余白判定の許容誤差（view px）。浮動小数の丸めによる誤検知を防ぐ。 */
private const val MARGIN_EPSILON = 0.5f

/** 画像がクロップ矩形を完全に覆う最小倍率（cover）。初期表示とズーム上限の基準。 */
private fun computeCoverScale(bmpW: Float, bmpH: Float, cropW: Float, cropH: Float): Float =
    max(cropW / bmpW, cropH / bmpH)

/** 画像全体がクロップ矩形に収まる倍率（fit）。ズーム下限 = 「引き」の限界。 */
private fun computeFitScale(bmpW: Float, bmpH: Float, cropW: Float, cropH: Float): Float =
    min(cropW / bmpW, cropH / bmpH)

/**
 * Hardware-accelerated canvases reject bitmaps larger than ~100MB, so cap the
 * decoded size at 4096px on the longest side (4096 * 4096 * 4B = 64MB). This
 * also stays within the GPU max texture size of virtually all devices, and is
 * still well above any screen resolution the crop result will be shown at.
 */
private const val MAX_DECODE_DIMENSION = 4096

/**
 * Decode the image at [uri], subsampling large images so that neither side
 * exceeds [MAX_DECODE_DIMENSION]. Returns null if the image cannot be opened
 * or decoded.
 */
private fun decodeSampledBitmap(context: Context, uri: Uri): Bitmap? {
    // First pass: read only the image bounds. Note decodeStream always
    // returns null with inJustDecodeBounds, so success is checked via
    // outWidth/outHeight rather than the return value.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = context.contentResolver.openInputStream(uri) ?: return null
    boundsStream.use { inputStream ->
        BitmapFactory.decodeStream(inputStream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    // inSampleSize must be a power of 2; pick the smallest one that brings
    // both sides under the cap.
    var inSampleSize = 1
    while (bounds.outWidth / inSampleSize > MAX_DECODE_DIMENSION ||
        bounds.outHeight / inSampleSize > MAX_DECODE_DIMENSION
    ) {
        inSampleSize *= 2
    }

    val options = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
    // Re-open the stream for the actual decode.
    return context.contentResolver.openInputStream(uri)?.use { inputStream ->
        BitmapFactory.decodeStream(inputStream, null, options)
    }
}

/**
 * Crop the visible area within the crop rect, save to internal storage, and
 * return the resulting file name together with the normalized [CropData] so the
 * crop position can be restored later for non-destructive re-cropping.
 *
 * 「引き」構図ではクロップ枠が画像の外にはみ出す。その場合は [fill] の指定で
 * 余白を塗った上に画像を合成する（プレビューと同じ [BackgroundFillRenderer]）。
 * [fill] が null のときは従来どおり画像がクロップ枠を覆っている前提。
 */
private fun cropAndSave(
    context: Context,
    bitmap: Bitmap,
    scale: Float,
    offset: Offset,
    cropRect: Rect,
    rotationDegrees: Int,
    originalUri: String,
    fill: BackgroundFill?
): CropResult? {

    return try {
        // Map crop rect back to original bitmap coordinates. 引き構図では負値や
        // 画像サイズ超になり得るため、クランプせずそのまま保持する。
        val srcLeft = (cropRect.left - offset.x) / scale
        val srcTop = (cropRect.top - offset.y) / scale
        val srcWidth = cropRect.width / scale
        val srcHeight = cropRect.height / scale

        // 出力解像度はソース画素基準。引き構図では画像より大きくなり得るため、
        // デコード時と同じ上限 (MAX_DECODE_DIMENSION) で全体を縮小してキャップする。
        var outW = srcWidth.roundToInt().coerceAtLeast(1)
        var outH = srcHeight.roundToInt().coerceAtLeast(1)
        val longest = max(outW, outH)
        if (longest > MAX_DECODE_DIMENSION) {
            val shrink = MAX_DECODE_DIMENSION.toFloat() / longest
            outW = (outW * shrink).roundToInt().coerceAtLeast(1)
            outH = (outH * shrink).roundToInt().coerceAtLeast(1)
        }

        // クロップ枠 (view px) → 出力 (px) の係数から、画像の描画先矩形を求める。
        val fx = outW / cropRect.width
        val fy = outH / cropRect.height
        val dst = android.graphics.RectF(
            (offset.x - cropRect.left) * fx,
            (offset.y - cropRect.top) * fy,
            (offset.x - cropRect.left + bitmap.width * scale) * fx,
            (offset.y - cropRect.top + bitmap.height * scale) * fy
        )
        val verticalMargins = bitmap.height * scale < cropRect.height - MARGIN_EPSILON
        val composed = BackgroundFillRenderer.render(
            bitmap, dst, outW, outH, fill, verticalMargins
        )

        // Save to internal storage (filesDir/wallpapers)
        val dir = WallpaperStorage.dir(context)
        if (!dir.exists()) dir.mkdirs()

        val fileName = WallpaperStorage.newFileName()
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            composed.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        composed.recycle()

        // 正規化クロップ情報（回転後ビットマップ基準・クランプなし）
        val cropData = CropData(
            rotation = rotationDegrees % 360,
            nLeft = srcLeft / bitmap.width,
            nTop = srcTop / bitmap.height,
            nWidth = srcWidth / bitmap.width,
            nHeight = srcHeight / bitmap.height,
            bgMode = fill?.modeString(),
            bgColor = fill?.color,
            bgColor2 = fill?.color2
        )

        // Store only the relative file name so the reference survives a
        // backup restore / data-dir path change.
        CropResult(
            croppedUri = fileName,
            originalUri = originalUri,
            cropData = cropData
        )
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

/**
 * Get the device screen aspect ratio (width / height).
 * Uses DisplayMetrics to get the actual screen portrait dimensions.
 */
fun getDeviceAspectRatio(context: Context): Float {
    val dm = context.resources.displayMetrics
    val w = dm.widthPixels
    val h = dm.heightPixels
    // Always return portrait ratio (shorter side / longer side)
    val shorter = minOf(w, h).toFloat()
    val longer = maxOf(w, h).toFloat()
    return shorter / longer
}
