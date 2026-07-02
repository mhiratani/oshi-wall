package com.hilamalu.oshiwall.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.hilamalu.oshiwall.R
import kotlin.math.roundToInt

/** ダイアログ内プレビューの縦解像度（px）。実寸レンダリングと同じ合成経路を通す。 */
private const val PREVIEW_HEIGHT_PX = 480

/**
 * 「引き」構図で生まれた余白の塗り方を選ぶダイアログ。クロップ画面の確定時、
 * 画像がクロップ枠を覆っていない場合にのみ表示される。
 *
 * プレビューは最終保存と同じ [BackgroundFillRenderer.render] を縮小解像度で
 * 通すため、見た目のズレが原理的に生じない。
 *
 * @param bitmap クロップ画面で表示中の（回転適用済み）ビットマップ
 * @param imageOffsetInCrop クロップ枠左上を原点とした画像左上の位置（view px）
 * @param imageSize クロップ画面上での画像の描画サイズ（view px）
 * @param cropWidth / cropHeight クロップ枠のサイズ（view px）
 * @param verticalMargins true なら余白は上下（横長画像）、false なら左右
 * @param initialFill 前回保存時の塗り指定。あればモード・色を初期選択に反映する。
 */
@Composable
fun BackgroundFillDialog(
    bitmap: Bitmap,
    imageOffsetInCrop: androidx.compose.ui.geometry.Offset,
    imageSize: androidx.compose.ui.geometry.Size,
    cropWidth: Float,
    cropHeight: Float,
    verticalMargins: Boolean,
    initialFill: BackgroundFill?,
    onConfirm: (BackgroundFill) -> Unit,
    onCancel: () -> Unit
) {
    // 自動抽出色はビットマップごとに一度だけ計算する。
    val autoSolid = remember(bitmap) {
        BackgroundFillRenderer.autoSolidColor(bitmap, verticalMargins)
    }
    val autoGradient = remember(bitmap) {
        BackgroundFillRenderer.autoEdgeColors(bitmap, verticalMargins)
    }

    var mode by remember { mutableStateOf(initialFill?.mode ?: BackgroundFillMode.AUTO) }

    // 任意カラーは HSV で編集する。初期値は前回の SOLID 色、なければ自動抽出色。
    val initialCustom = if (initialFill?.mode == BackgroundFillMode.SOLID) {
        initialFill.color
    } else {
        autoSolid
    }
    val initialHsv = remember(initialCustom) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialCustom, it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember { mutableFloatStateOf(initialHsv[2]) }
    val customColor = android.graphics.Color.HSVToColor(
        floatArrayOf(hue, saturation, brightness)
    )

    val currentFill = when (mode) {
        BackgroundFillMode.AUTO -> BackgroundFill(BackgroundFillMode.AUTO, autoSolid)
        BackgroundFillMode.SOLID -> BackgroundFill(BackgroundFillMode.SOLID, customColor)
        BackgroundFillMode.GRADIENT -> BackgroundFill(
            BackgroundFillMode.GRADIENT, autoGradient.first, autoGradient.second
        )
    }

    // 縮小プレビューを最終保存と同じ経路で合成する。
    val previewBitmap = remember(bitmap, currentFill) {
        val outH = PREVIEW_HEIGHT_PX
        val outW = (outH * cropWidth / cropHeight).roundToInt().coerceAtLeast(1)
        val fx = outW / cropWidth
        val fy = outH / cropHeight
        BackgroundFillRenderer.render(
            source = bitmap,
            dst = RectF(
                imageOffsetInCrop.x * fx,
                imageOffsetInCrop.y * fy,
                (imageOffsetInCrop.x + imageSize.width) * fx,
                (imageOffsetInCrop.y + imageSize.height) * fy
            ),
            outWidth = outW,
            outHeight = outH,
            fill = currentFill,
            verticalGradient = verticalMargins
        )
    }
    DisposableEffect(previewBitmap) {
        onDispose {
            if (!previewBitmap.isRecycled) previewBitmap.recycle()
        }
    }

    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.image_crop_bg_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = stringResource(R.string.image_crop_bg_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )

                // プレビュー（デバイス比率）
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(220.dp)
                        .aspectRatio(cropWidth / cropHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(12.dp)
                        )
                )

                Column(modifier = Modifier.padding(top = 12.dp)) {
                    FillModeOption(
                        label = stringResource(R.string.image_crop_bg_auto),
                        selected = mode == BackgroundFillMode.AUTO,
                        swatch = listOf(Color(autoSolid)),
                        onSelect = { mode = BackgroundFillMode.AUTO }
                    )
                    FillModeOption(
                        label = stringResource(R.string.image_crop_bg_solid),
                        selected = mode == BackgroundFillMode.SOLID,
                        swatch = listOf(Color(customColor)),
                        onSelect = { mode = BackgroundFillMode.SOLID }
                    )
                    FillModeOption(
                        label = stringResource(R.string.image_crop_bg_gradient),
                        selected = mode == BackgroundFillMode.GRADIENT,
                        swatch = listOf(Color(autoGradient.first), Color(autoGradient.second)),
                        onSelect = { mode = BackgroundFillMode.GRADIENT }
                    )
                }

                // 任意カラー選択時のみ HSV スライダーを表示
                if (mode == BackgroundFillMode.SOLID) {
                    HsvSlider(
                        label = stringResource(R.string.image_crop_bg_hue),
                        value = hue,
                        valueRange = 0f..360f,
                        onValueChange = { hue = it }
                    )
                    HsvSlider(
                        label = stringResource(R.string.image_crop_bg_saturation),
                        value = saturation,
                        valueRange = 0f..1f,
                        onValueChange = { saturation = it }
                    )
                    HsvSlider(
                        label = stringResource(R.string.image_crop_bg_brightness),
                        value = brightness,
                        valueRange = 0f..1f,
                        onValueChange = { brightness = it }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.image_crop_cancel))
                    }
                    Button(
                        onClick = { onConfirm(currentFill) },
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text(stringResource(R.string.image_crop_bg_apply))
                    }
                }
            }
        }
    }
}

/** ラジオボタン＋ラベル＋色見本 1 行分。 */
@Composable
private fun FillModeOption(
    label: String,
    selected: Boolean,
    swatch: List<Color>,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            swatch.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(color)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(6.dp)
                        )
                )
            }
        }
    }
}

@Composable
private fun HsvSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(end = 8.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.weight(1f)
        )
    }
}
