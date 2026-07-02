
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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * フルスクリーンの Dialog として表示するクロップ画面。
 * 呼び出し元の画面に重ねる形だと NavGraph 側のボトムナビ
 * （壁紙/切替タイミング）が残って操作できてしまうため、モーダルにして
 * 背後への操作を遮断する。戻るボタン/外側タップはキャンセル扱い。
 */
@Composable
fun ImageCropScreen(
    imageUri: String,
    onCropComplete: (String) -> Unit,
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
            onCropComplete = onCropComplete,
            onCancel = onCancel
        )
    }
}

@Composable
private fun ImageCropContent(
    imageUri: String,
    onCropComplete: (String) -> Unit,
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

    // Rotation in 90deg increments (0, 90, 180, 270)
    var rotationDegrees by remember { mutableIntStateOf(0) }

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
    var minScale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var initialized by remember { mutableStateOf(false) }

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

        // Compute scale: for portrait images match height; for landscape cover crop rect
        val newScale = if (bmpH >= bmpW) {
            val scaleByHeight = cropH / bmpH
            val scaledW = bmpW * scaleByHeight
            if (scaledW >= cropW) scaleByHeight else cropW / bmpW
        } else {
            max(cropW / bmpW, cropH / bmpH)
        }

        val newOffset = Offset(
            cropRect.center.x - bmpW * newScale / 2f,
            cropRect.center.y - bmpH * newScale / 2f
        )

        minScale = newScale
        scale = newScale
        offset = newOffset
        initialized = true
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
                .pointerInput(minScale, displayBitmap) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(
                            minScale,
                            minScale * 5f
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
                                // Image narrower than crop rect: center horizontally
                                newOffsetX = cropRect.left + (cropRect.width - imgW) / 2f
                            }
                            if (imgH >= cropRect.height) {
                                newOffsetY = newOffsetY.coerceIn(
                                    cropRect.bottom - imgH,
                                    cropRect.top
                                )
                            } else {
                                // Image shorter than crop rect: center vertically
                                newOffsetY = cropRect.top + (cropRect.height - imgH) / 2f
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

            Button(
                onClick = {
                    val croppedUri = cropAndSave(context, displayBitmap, scale, offset, cropRect)
                    if (croppedUri != null) {
                        onCropComplete(croppedUri)
                    } else {
                        onCancel()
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
}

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
 * Crop the visible area within the crop rect and save to internal storage.
 */
private fun cropAndSave(
    context: Context,
    bitmap: Bitmap,
    scale: Float,
    offset: Offset,
    cropRect: Rect
): String? {
    return try {
        // Map crop rect back to original bitmap coordinates
        val srcLeft = ((cropRect.left - offset.x) / scale).roundToInt().coerceIn(0, bitmap.width - 1)
        val srcTop = ((cropRect.top - offset.y) / scale).roundToInt().coerceIn(0, bitmap.height - 1)
        val srcWidth = (cropRect.width / scale).roundToInt().coerceIn(1, bitmap.width - srcLeft)
        val srcHeight = (cropRect.height / scale).roundToInt().coerceIn(1, bitmap.height - srcTop)

        val cropped = Bitmap.createBitmap(bitmap, srcLeft, srcTop, srcWidth, srcHeight)

        // Save to internal storage (filesDir/wallpapers)
        val dir = WallpaperStorage.dir(context)
        if (!dir.exists()) dir.mkdirs()

        val fileName = WallpaperStorage.newFileName()
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        cropped.recycle()

        // Store only the relative file name so the reference survives a
        // backup restore / data-dir path change.
        fileName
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
