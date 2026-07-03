package com.hilamalu.oshiwall.ui.wallpaper

/**
 * 壁紙一覧のレイアウト表示モード。
 *
 * - [GRID_HORIZONTAL]: デバイス比サムネを2列・縦スクロールで並べる表示。
 * - [LIST_VERTICAL]:   正方形サムネを3列・縦スクロールで並べる表示。
 *
 * 永続化は SharedPreferences に [name] 文字列として保存する。
 */
enum class WallpaperLayoutMode {
    GRID_HORIZONTAL,
    LIST_VERTICAL;

    companion object {
        /** 永続化文字列を enum に戻す。未知 / null の場合は [GRID_HORIZONTAL] を返す。 */
        fun fromStorage(value: String?): WallpaperLayoutMode {
            if (value == null) return GRID_HORIZONTAL
            return entries.firstOrNull { it.name == value } ?: GRID_HORIZONTAL
        }
    }
}
