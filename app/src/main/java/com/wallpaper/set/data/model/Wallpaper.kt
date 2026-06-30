package com.hilamalu.oshiwall.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wallpapers")
data class Wallpaper(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val imageUri: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    // Empty companion object so external helpers (e.g. BackupManager) can
    // hang `fromJson` extensions off `Wallpaper.Companion`.
    companion object
}
