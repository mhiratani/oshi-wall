package com.wallpaper.set.ui.wallpaper

import android.app.Application
import android.app.WallpaperManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.model.Wallpaper
import com.wallpaper.set.data.model.WallpaperTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class WallpaperListViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as SetWallpaperApp).wallpaperRepository

    val wallpapers: StateFlow<List<Wallpaper>> = repository.allWallpapers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // User-facing message (success/error)
    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    // Loading state for wallpaper setting
    private val _isSettingWallpaper = MutableStateFlow(false)
    val isSettingWallpaper: StateFlow<Boolean> = _isSettingWallpaper.asStateFlow()

    fun clearMessage() {
        _userMessage.value = null
    }

    fun deleteWallpaper(wallpaper: Wallpaper) {
        viewModelScope.launch {
            try {
                // Delete the cropped image file from internal storage if it exists
                deleteInternalFileIfExists(wallpaper.imageUri)
                repository.delete(wallpaper)
            } catch (e: Exception) {
                e.printStackTrace()
                _userMessage.value = "削除に失敗しました"
            }
        }
    }

    fun setWallpaperNow(wallpaper: Wallpaper, target: WallpaperTarget) {
        viewModelScope.launch {
            _isSettingWallpaper.value = true
            try {
                val context = getApplication<SetWallpaperApp>()
                val wallpaperManager = WallpaperManager.getInstance(context)
                val uri = Uri.parse(wallpaper.imageUri)

                // Decode with downsampling to avoid OOM for large images
                val bitmap = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val options = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    BitmapFactory.decodeStream(inputStream, null, options)

                    // Calculate inSampleSize based on screen resolution
                    val dm = context.resources.displayMetrics
                    val targetWidth = dm.widthPixels
                    val targetHeight = dm.heightPixels
                    options.inSampleSize = calculateInSampleSize(options, targetWidth, targetHeight)
                    options.inJustDecodeBounds = false

                    // Re-open stream for actual decode
                    context.contentResolver.openInputStream(uri)?.use { decodeStream ->
                        BitmapFactory.decodeStream(decodeStream, null, options)
                    }
                }

                if (bitmap != null) {
                    wallpaperManager.setBitmap(bitmap, null, true, target.flag)
                    bitmap.recycle()
                    _userMessage.value = "壁紙を設定しました"
                } else {
                    _userMessage.value = "画像の読み込みに失敗しました"
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _userMessage.value = "壁紙の設定に失敗しました: ${e.localizedMessage ?: "不明なエラー"}"
            } finally {
                _isSettingWallpaper.value = false
            }
        }
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    /**
     * Delete a cropped wallpaper file from internal storage if the URI points to one.
     */
    private fun deleteInternalFileIfExists(uriString: String) {
        try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val file = File(uri.path ?: return)
                if (file.exists() && file.absolutePath.contains("wallpapers")) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
            // Ignore deletion errors
        }
    }
}
