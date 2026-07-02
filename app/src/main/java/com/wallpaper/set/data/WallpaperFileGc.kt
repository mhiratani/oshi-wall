package com.hilamalu.oshiwall.data

import android.content.Context
import android.util.Log
import com.hilamalu.oshiwall.data.db.WallpaperDao

/**
 * 孤児画像ファイルの回収（起動時 GC）。
 *
 * `filesDir/wallpapers` 内のファイルのうち、どの [com.hilamalu.oshiwall.data.model.Wallpaper]
 * 行からも参照されていない（imageUri でも originalUri でもない）ものを削除する。
 *
 * 想定する孤児の発生源:
 *  - 編集画面で画像を差し替えたが保存せず離脱した場合の未保存 JPG / 元画像
 *  - クロップし直しの中間ファイルなど、UI 層の掃除で取りこぼしたもの
 *
 * 安全性:
 *  - **DB が参照するファイル集合に含まれないものだけ**削除するため、使用中の
 *    ファイルを消すことはない。
 *  - レガシー元画像生成（[LegacyOriginalMigration]）の *後* に実行すること。
 *    先に GC すると、まだ originalUri が付いていないクロップ JPG を…とはならない
 *    （imageUri は常に参照集合に入るので消えない）が、順序を守る方が意図が明確。
 */
object WallpaperFileGc {

    private const val TAG = "WallpaperFileGc"

    /** DB から参照されていない wallpapers ディレクトリ内のファイルを削除する。 */
    suspend fun run(context: Context, dao: WallpaperDao) {
        try {
            val referenced = HashSet<String>()
            for (w in dao.getAllSnapshot()) {
                referenced.add(WallpaperStorage.resolveFile(context, w.imageUri).name)
                w.originalUri?.takeIf { it.isNotBlank() }?.let {
                    referenced.add(WallpaperStorage.resolveFile(context, it).name)
                }
            }

            val dir = WallpaperStorage.dir(context)
            val files = dir.listFiles() ?: return
            var deleted = 0
            for (file in files) {
                if (file.isFile && file.name !in referenced) {
                    if (file.delete()) deleted++
                }
            }
            if (deleted > 0) Log.i(TAG, "Deleted $deleted orphan wallpaper file(s)")
        } catch (e: Exception) {
            Log.e(TAG, "Wallpaper file GC failed", e)
        }
    }
}
