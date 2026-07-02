package com.hilamalu.oshiwall.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.hilamalu.oshiwall.data.model.CropData
import kotlin.math.max
import kotlin.math.roundToInt

/** 余白の塗り方。[CropData.bgMode] の型付き表現。 */
enum class BackgroundFillMode { AUTO, SOLID, GRADIENT }

/**
 * 余白の塗りつぶし指定。色は常に**解決済み**の値を持つ（AUTO でも抽出結果を保持する）。
 * こうしておくことで [CropData] へそのまま保存でき、再クロップ時に同じ見た目を
 * 復元できる。
 *
 * @param color  塗り色。AUTO/SOLID では単色、GRADIENT では開始色（上端/左端側）。
 * @param color2 GRADIENT の終了色（下端/右端側）。単色モードでは未使用。
 */
data class BackgroundFill(
    val mode: BackgroundFillMode,
    val color: Int,
    val color2: Int = color
) {
    fun modeString(): String = when (mode) {
        BackgroundFillMode.AUTO -> CropData.BG_MODE_AUTO
        BackgroundFillMode.SOLID -> CropData.BG_MODE_SOLID
        BackgroundFillMode.GRADIENT -> CropData.BG_MODE_GRADIENT
    }

    companion object {
        /** [CropData] に保存された背景フィルを復元する。未設定なら null。 */
        fun fromCropData(cropData: CropData?): BackgroundFill? {
            val mode = when (cropData?.bgMode) {
                CropData.BG_MODE_AUTO -> BackgroundFillMode.AUTO
                CropData.BG_MODE_SOLID -> BackgroundFillMode.SOLID
                CropData.BG_MODE_GRADIENT -> BackgroundFillMode.GRADIENT
                else -> return null
            }
            val color = cropData.bgColor ?: return null
            return BackgroundFill(mode, color, cropData.bgColor2 ?: color)
        }
    }
}

/**
 * 余白フィルの色抽出と合成描画。クロップ画面のプレビューと最終保存の両方から
 * 同じ実装を使うことで「プレビューと実際の壁紙のズレ」を作らない。
 */
object BackgroundFillRenderer {

    /** 端の平均色を求めるときに読む帯の厚み（px）。 */
    private const val EDGE_BAND = 4

    /** 平均色計算で 1 辺あたりに読む最大サンプル数。 */
    private const val MAX_SAMPLES_PER_LINE = 256

    /**
     * 余白に隣接する画像両端の平均色を求める。
     *
     * @param verticalMargins true なら上下に余白（横長画像）→ 上端色と下端色、
     *   false なら左右に余白（縦長すぎる画像）→ 左端色と右端色を返す。
     * @return (開始側の色, 終了側の色)
     */
    fun autoEdgeColors(bitmap: Bitmap, verticalMargins: Boolean): Pair<Int, Int> {
        return if (verticalMargins) {
            edgeAverageColor(bitmap, horizontalEdge = true, startSide = true) to
                edgeAverageColor(bitmap, horizontalEdge = true, startSide = false)
        } else {
            edgeAverageColor(bitmap, horizontalEdge = false, startSide = true) to
                edgeAverageColor(bitmap, horizontalEdge = false, startSide = false)
        }
    }

    /** 両端の平均色をさらに混ぜた「画像全体になじむ単色」。AUTO モードの既定色。 */
    fun autoSolidColor(bitmap: Bitmap, verticalMargins: Boolean): Int {
        val (c1, c2) = autoEdgeColors(bitmap, verticalMargins)
        return blend(c1, c2)
    }

    /**
     * 背景フィルの上に画像を合成した出力ビットマップを生成する。
     *
     * @param source 描画する画像（回転適用済み）
     * @param dst    出力キャンバス上で画像が占める矩形（キャンバス外にはみ出してよい）
     * @param outWidth / outHeight 出力サイズ（= クロップ枠のピクセルサイズ）
     * @param fill   余白の塗り指定。null なら塗らない（画像がキャンバスを覆う前提）
     * @param verticalGradient GRADIENT のとき、true なら上→下、false なら左→右
     */
    fun render(
        source: Bitmap,
        dst: RectF,
        outWidth: Int,
        outHeight: Int,
        fill: BackgroundFill?,
        verticalGradient: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (fill != null) {
            when (fill.mode) {
                BackgroundFillMode.AUTO, BackgroundFillMode.SOLID ->
                    canvas.drawColor(fill.color)

                BackgroundFillMode.GRADIENT -> {
                    val paint = Paint().apply {
                        shader = LinearGradient(
                            0f, 0f,
                            if (verticalGradient) 0f else outWidth.toFloat(),
                            if (verticalGradient) outHeight.toFloat() else 0f,
                            fill.color, fill.color2,
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, outWidth.toFloat(), outHeight.toFloat(), paint)
                }
            }
        }
        canvas.drawBitmap(source, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /**
     * 画像の 1 辺の平均色 (不透明) を求める。端 [EDGE_BAND] px の帯を、辺方向に
     * 最大 [MAX_SAMPLES_PER_LINE] 点サンプリングして平均する。
     *
     * @param horizontalEdge true なら水平の辺（上/下端）、false なら垂直の辺（左/右端）
     * @param startSide      true なら上端/左端、false なら下端/右端
     */
    private fun edgeAverageColor(
        bitmap: Bitmap,
        horizontalEdge: Boolean,
        startSide: Boolean
    ): Int {
        val lineLen = if (horizontalEdge) bitmap.width else bitmap.height
        val depth = if (horizontalEdge) bitmap.height else bitmap.width
        val band = EDGE_BAND.coerceAtMost(depth)
        val step = max(1, lineLen / MAX_SAMPLES_PER_LINE)

        var r = 0L
        var g = 0L
        var b = 0L
        var count = 0L
        for (d in 0 until band) {
            val cross = if (startSide) d else depth - 1 - d
            var i = 0
            while (i < lineLen) {
                val pixel = if (horizontalEdge) {
                    bitmap.getPixel(i, cross)
                } else {
                    bitmap.getPixel(cross, i)
                }
                r += Color.red(pixel)
                g += Color.green(pixel)
                b += Color.blue(pixel)
                count++
                i += step
            }
        }
        if (count == 0L) return Color.BLACK
        return Color.rgb(
            (r.toFloat() / count).roundToInt(),
            (g.toFloat() / count).roundToInt(),
            (b.toFloat() / count).roundToInt()
        )
    }

    private fun blend(c1: Int, c2: Int): Int = Color.rgb(
        (Color.red(c1) + Color.red(c2)) / 2,
        (Color.green(c1) + Color.green(c2)) / 2,
        (Color.blue(c1) + Color.blue(c2)) / 2
    )
}
