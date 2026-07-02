package com.hilamalu.oshiwall.data

import android.content.Context
import android.util.Log
import com.hilamalu.oshiwall.data.db.WallpaperDao
import com.hilamalu.oshiwall.data.model.CropData

/**
 * 【製品版リリース時に削除可能】レガシー壁紙の元画像一括生成。
 *
 * 3点保存（元画像＋クロップ座標＋クロップ後JPG）導入前に登録された壁紙は
 * `originalUri == null`（元画像を持たない）。この状態だと編集画面の「クロップし直す」
 * が非破壊にできない。クローズドテスト中の今のうちに、初回起動で全レガシー行の
 * クロップ済み JPG を元画像としてコピーし、`originalUri` と全体を表す `cropData` を
 * 埋めておく。これにより「アプリ内の全壁紙が必ず元画像を持つ」不変条件が成立し、
 * 呼び出し側（クロップ画面など）のレガシー分岐を将来まとめて削除できる。
 *
 * 冪等性: `originalUri != null` の行はスキップするので複数回実行しても安全。
 * SharedPreferences のフラグで通常は初回のみ実行する。
 */
object LegacyOriginalMigration {

    private const val TAG = "LegacyOriginalMigration"
    private const val PREFS_NAME = "legacy_original_migration"
    private const val KEY_DONE = "done"

    /** 元画像を持たないレガシー行に元画像＋cropData を付与する。 */
    suspend fun runIfNeeded(context: Context, dao: WallpaperDao) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_DONE, false)) return

        try {
            val all = dao.getAllSnapshot()
            // 全体を表す cropData（回転なし・矩形は画像全体）。既存のクロップ済み JPG は
            // そのまま元画像とするため、クロップ矩形は「全体」で妥当。
            val wholeCropJson = CropData(
                rotation = 0,
                nLeft = 0f,
                nTop = 0f,
                nWidth = 1f,
                nHeight = 1f
            ).toJson()

            for (w in all) {
                if (!w.originalUri.isNullOrBlank()) continue
                val srcUri = WallpaperStorage.resolveUri(context, w.imageUri)
                val originalName = WallpaperStorage.importOriginal(context, srcUri)
                if (originalName == null) {
                    Log.w(TAG, "Failed to copy original for wallpaper id=${w.id}")
                    continue
                }
                dao.update(
                    w.copy(
                        originalUri = originalName,
                        cropData = w.cropData ?: wholeCropJson
                    )
                )
            }
            prefs.edit().putBoolean(KEY_DONE, true).apply()
        } catch (e: Exception) {
            // 失敗しても致命的ではない（次回起動で再試行）。フラグは立てない。
            Log.e(TAG, "Legacy original migration failed", e)
        }
    }
}
