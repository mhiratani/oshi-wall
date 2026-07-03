package com.hilamalu.oshiwall.ui.wallpaper

/**
 * 壁紙一覧のレイアウト表示モード。
 *
 * - [PREVIEW]: デバイス比サムネを2列・縦スクロールで並べる表示。
 * - [CROP]:    正方形サムネを3列・縦スクロールで並べる表示。
 *
 * 永続化は SharedPreferences に [name] 文字列として保存する。
 */
enum class WallpaperLayoutMode {
    PREVIEW,
    CROP;

    companion object {
        /** 永続化文字列を enum に戻す。未知 / null の場合は [PREVIEW] を返す。 */
        fun fromStorage(value: String?): WallpaperLayoutMode {
            if (value == null) return PREVIEW
            return entries.firstOrNull { it.name == value } ?: PREVIEW
        }
    }
}
