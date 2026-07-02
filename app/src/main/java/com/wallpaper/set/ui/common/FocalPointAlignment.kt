package com.hilamalu.oshiwall.ui.common

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.hilamalu.oshiwall.data.model.Wallpaper
import kotlin.math.roundToInt

/**
 * ContentScale.Crop で切り抜かれるサムネイルを、画像の注目点
 * （[Wallpaper.focalX] / [Wallpaper.focalY]・正規化座標）ができるだけ
 * 枠の中央に来るように寄せる Alignment。
 *
 * はみ出している軸だけ注目点へ寄せ、端を超えては動かさない
 * （余白が出る側は従来どおり中央）。
 */
class FocalPointAlignment(
    private val focalX: Float,
    private val focalY: Float
) : Alignment {

    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection) =
        IntOffset(
            alignAxis(size.width, space.width, focalX),
            alignAxis(size.height, space.height, focalY)
        )

    private fun alignAxis(size: Int, space: Int, focal: Float): Int {
        // 収まっている軸は中央寄せ（Alignment.Center と同じ）
        if (size <= space) return (space - size) / 2
        // 注目点が枠中央に来るオフセット。画像の端が枠内に入らない範囲でクランプ。
        return (space / 2f - focal * size).roundToInt().coerceIn(space - size, 0)
    }
}

/**
 * サムネイル表示用の Alignment。注目点が未計算（null）の間はセンタークロップ。
 */
fun Wallpaper.thumbnailAlignment(): Alignment {
    val x = focalX
    val y = focalY
    return if (x == null || y == null) Alignment.Center else FocalPointAlignment(x, y)
}
