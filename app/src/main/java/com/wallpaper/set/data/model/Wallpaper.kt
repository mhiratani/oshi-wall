package com.hilamalu.oshiwall.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wallpapers")
data class Wallpaper(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    /**
     * クロップ後 JPG のファイル名。壁紙適用（今すぐ/時刻/画面OFF）と一覧サムネは
     * 常にこれを使う。既に画面アスペクト比へクロップ済みなので、システムが左上基準で
     * 貼っても見た目がずれない。
     */
    val imageUri: String,
    /**
     * 元画像（無加工）のファイル名。編集画面で「クロップし直す」ときの非破壊ソース。
     * null はレガシー行（元画像を保持していない）。その場合は [imageUri] を
     * ソースにフォールバックする。
     */
    val originalUri: String? = null,
    /**
     * [originalUri] に対するクロップ矩形の正規化情報（[CropData] の JSON）。
     * 編集時に前回のクロップ位置を復元するために使う。null なら未設定。
     */
    val cropData: String? = null,
    /**
     * [imageUri]（クロップ後 JPG）内の注目点の正規化座標 (0..1)。サムネイルが
     * 画像と異なるアスペクト比で切り抜かれるとき、センターではなくこの点を
     * できるだけ中央に寄せて表示する（顔・被写体が欠けないように）。
     *
     * ML Kit（顔検出→被写体検出）で起動時にバックフィル計算される派生データ。
     * null は未計算（表示はセンターにフォールバック）。画像を差し替え・再クロップ
     * すると null に戻り、次回バックフィルで再計算される。
     */
    val focalX: Float? = null,
    val focalY: Float? = null,
    val createdAt: Long = System.currentTimeMillis()
) {

    // Empty companion object so external helpers (e.g. BackupManager) can
    // hang `fromJson` extensions off `Wallpaper.Companion`.
    companion object
}
