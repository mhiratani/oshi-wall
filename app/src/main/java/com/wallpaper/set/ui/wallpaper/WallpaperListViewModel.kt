package com.wallpaper.set.ui.wallpaper

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.WallpaperApplier
import com.wallpaper.set.data.WallpaperStorage
import com.wallpaper.set.data.model.Wallpaper
import com.wallpaper.set.data.model.WallpaperTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    /** Surface a one-shot message via the same Snackbar used for set/delete. */
    fun showMessage(message: String) {
        _userMessage.value = message
    }

    fun deleteWallpaper(wallpaper: Wallpaper) {
        viewModelScope.launch {
            try {
                // Delete the cropped image file from internal storage if it exists
                WallpaperStorage.deleteIfExists(getApplication(), wallpaper.imageUri)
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
                val uri = WallpaperStorage.resolveUri(context, wallpaper.imageUri)
                val applied = WallpaperApplier.apply(context, uri, target.flag)
                _userMessage.value = if (applied) {
                    "壁紙を設定しました"
                } else {
                    "画像の読み込みに失敗しました"
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _userMessage.value = "壁紙の設定に失敗しました: ${e.localizedMessage ?: "不明なエラー"}"
            } finally {
                _isSettingWallpaper.value = false
            }
        }
    }
}
