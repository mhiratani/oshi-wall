package com.hilamalu.oshiwall.data.focal

import android.content.Context
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.db.WallpaperDao
import com.hilamalu.oshiwall.data.focal.FocalPointDetector.FocalResult
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * focalX/focalY が未計算（NULL）の壁紙を順次検出して埋めるバックフィル。
 *
 * DB の Flow を購読し続けるので、起動時の既存行だけでなく、その後の取り込みや
 * 再クロップ（編集保存時に focal は NULL に戻る）も自動で拾う。1件ずつ直列に
 * 処理するため、取り込み直後のスクロールを阻害しない。
 *
 * 永続化ルール:
 *  - 検出成功            → 検出した注目点を保存
 *  - 検出できたが対象なし → センター (0.5, 0.5) を保存（再計算不要の確定値）
 *  - 検出を実行できない   → 保存せずスキップ（このプロセス中は再試行しない。
 *                          モデル未ダウンロード等は次回起動時に解消されている想定）
 */
object FocalPointBackfill {

    suspend fun run(context: Context, dao: WallpaperDao) {
        // Unavailable だった行。ホットループ（NULL のまま → 同じ emission → 再検出）
        // を避けるため、このプロセスでは再試行しない。
        val unavailable = mutableSetOf<Long>()

        dao.getAll()
            .map { list -> list.filter { it.focalX == null || it.focalY == null } }
            .distinctUntilChanged()
            .collect { pending ->
                for (wallpaper in pending) {
                    if (wallpaper.id in unavailable) continue
                    val file = WallpaperStorage.resolveFile(context, wallpaper.imageUri)
                    when (val result = FocalPointDetector.detect(file)) {
                        is FocalResult.Found ->
                            dao.updateFocalPoint(wallpaper.id, wallpaper.imageUri, result.x, result.y)
                        FocalResult.None ->
                            dao.updateFocalPoint(wallpaper.id, wallpaper.imageUri, 0.5f, 0.5f)
                        FocalResult.Unavailable ->
                            unavailable += wallpaper.id
                    }
                }
            }
    }
}
