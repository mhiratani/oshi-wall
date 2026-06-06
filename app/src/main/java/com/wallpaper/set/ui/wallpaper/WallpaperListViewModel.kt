package com.wallpaper.set.ui.wallpaper

import android.app.Application
import android.content.Context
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

    // ─── レイアウト表示モード（横並び/縦並び）の状態と永続化 ─────────
    // SharedPreferences に保存して、再起動後も最後に選んだモードを再現する。
    private val prefs = application.getSharedPreferences(
        PREFS_NAME, Context.MODE_PRIVATE
    )

    private val _layoutMode = MutableStateFlow(
        WallpaperLayoutMode.fromStorage(prefs.getString(KEY_LAYOUT_MODE, null))
    )
    val layoutMode: StateFlow<WallpaperLayoutMode> = _layoutMode.asStateFlow()

    /** 横/縦の表示モードを切り替えて永続化する。 */
    fun setLayoutMode(mode: WallpaperLayoutMode) {
        if (_layoutMode.value == mode) return
        _layoutMode.value = mode
        prefs.edit().putString(KEY_LAYOUT_MODE, mode.name).apply()
    }

    /** 現在のモードと逆のモードに切り替える便宜メソッド。 */
    fun toggleLayoutMode() {
        val next = when (_layoutMode.value) {
            WallpaperLayoutMode.GRID_HORIZONTAL -> WallpaperLayoutMode.LIST_VERTICAL
            WallpaperLayoutMode.LIST_VERTICAL -> WallpaperLayoutMode.GRID_HORIZONTAL
        }
        setLayoutMode(next)
    }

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

    companion object {
        private const val PREFS_NAME = "wallpaper_ui_prefs"
        private const val KEY_LAYOUT_MODE = "wallpaper_layout_mode"
    }
}
