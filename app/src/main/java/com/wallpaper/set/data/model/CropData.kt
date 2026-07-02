package com.hilamalu.oshiwall.data.model

import org.json.JSONObject

/**
 * 元画像に対するクロップ情報を、元画像サイズに依存しない**正規化座標**で保持する。
 *
 * 座標は「回転を適用した後のビットマップ」を基準とし、その幅・高さを 1.0 とした
 * 割合 (0.0〜1.0) で矩形を表す。こうしておくことで:
 *  - 元画像の解像度が変わっても（再デコードのサンプリング差など）位置が保てる
 *  - 編集画面で前回のクロップ位置を厳密に復元できる
 *
 * 「引き」構図（画像がクロップ枠を覆わない）を許容するため、矩形は画像の外に
 * はみ出してもよい: nLeft/nTop は負、nWidth/nHeight は 1.0 超になり得る。
 * はみ出した余白は背景フィル（bgMode/bgColor/bgColor2）で塗りつぶされる。
 *
 * 機種変等でデバイスのアスペクト比が変わった場合は、この矩形の縦横比と
 * 一致しなくなるため、呼び出し側でセンター基準に再初期化する（=このデータを無視する）。
 *
 * @param rotation 90度単位の回転 (0/90/180/270)
 * @param nLeft    回転後ビットマップ幅に対するクロップ左端の割合
 * @param nTop     回転後ビットマップ高さに対するクロップ上端の割合
 * @param nWidth   回転後ビットマップ幅に対するクロップ幅の割合
 * @param nHeight  回転後ビットマップ高さに対するクロップ高さの割合
 * @param bgMode   余白の塗り方 ([BG_MODE_AUTO]/[BG_MODE_SOLID]/[BG_MODE_GRADIENT])。
 *                 null は余白なし（従来どおりのカバー構図）。
 * @param bgColor  塗り色 (ARGB)。auto/solid では単色、gradient では開始色。
 * @param bgColor2 gradient の終了色。
 */
data class CropData(
    val rotation: Int,
    val nLeft: Float,
    val nTop: Float,
    val nWidth: Float,
    val nHeight: Float,
    val bgMode: String? = null,
    val bgColor: Int? = null,
    val bgColor2: Int? = null
) {
    fun toJson(): String = JSONObject().apply {
        put("rotation", rotation)
        put("nLeft", nLeft.toDouble())
        put("nTop", nTop.toDouble())
        put("nWidth", nWidth.toDouble())
        put("nHeight", nHeight.toDouble())
        // 背景フィルは余白があるときだけ書き出す。旧バージョンの読み手は
        // opt* で読むため未知フィールドを無視でき、後方互換が保たれる。
        if (bgMode != null) {
            put("bgMode", bgMode)
            bgColor?.let { put("bgColor", it) }
            bgColor2?.let { put("bgColor2", it) }
        }
    }.toString()

    /** クロップ矩形のアスペクト比（幅/高さ）を、元画像の実寸を渡して求める。 */
    fun aspectRatio(bitmapWidth: Int, bitmapHeight: Int): Float {
        val w = nWidth * bitmapWidth
        val h = nHeight * bitmapHeight
        return if (h <= 0f) 0f else w / h
    }

    companion object {
        /** 余白を画像端の平均色（単色）で自動的に塗る。 */
        const val BG_MODE_AUTO = "auto"

        /** 余白をユーザーが選んだ単色で塗る。 */
        const val BG_MODE_SOLID = "solid"

        /** 余白を画像両端の平均色をつなぐグラデーションで塗る。 */
        const val BG_MODE_GRADIENT = "gradient"

        /** DB/バックアップに保存した JSON 文字列から復元する。壊れていれば null。 */
        fun fromJsonOrNull(json: String?): CropData? {
            if (json.isNullOrBlank()) return null
            return try {
                val o = JSONObject(json)
                CropData(
                    rotation = o.optInt("rotation", 0),
                    nLeft = o.optDouble("nLeft", 0.0).toFloat(),
                    nTop = o.optDouble("nTop", 0.0).toFloat(),
                    nWidth = o.optDouble("nWidth", 1.0).toFloat(),
                    nHeight = o.optDouble("nHeight", 1.0).toFloat(),
                    bgMode = o.optString("bgMode").takeIf { it.isNotEmpty() },
                    bgColor = if (o.has("bgColor")) o.optInt("bgColor") else null,
                    bgColor2 = if (o.has("bgColor2")) o.optInt("bgColor2") else null
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
