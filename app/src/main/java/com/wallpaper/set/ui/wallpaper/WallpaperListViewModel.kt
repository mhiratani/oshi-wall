package com.hilamalu.oshiwall.ui.wallpaper

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperApplier
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.data.model.WallpaperTarget
import com.hilamalu.oshiwall.ui.common.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WallpaperListViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as SetWallpaperApp).wallpaperRepository

    val wallpapers: StateFlow<List<Wallpaper>> = repository.allWallpapers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // User-facing message (success/error). Carries a string-resource ID so
    // the UI layer can resolve the message in the user's current locale.
    private val _userMessage = MutableStateFlow<UiMessage?>(null)
    val userMessage: StateFlow<UiMessage?> = _userMessage.asStateFlow()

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
    fun showMessage(message: UiMessage) {
        _userMessage.value = message
    }

    /**
     * Photo Picker で選択された画像を無題の壁紙として一括登録する。
     * Picker の uri は一時的な読み取り権限しかないため、即座に内部ストレージへ
     * コピーする。クロップやタイトルは後から編集画面で個別に行える。
     */
    fun importWallpapers(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val context = getApplication<SetWallpaperApp>()
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> WallpaperStorage.importImage(context, uri) }
            }
            imported.forEach { stored ->
                repository.insert(Wallpaper(title = "", imageUri = stored))
            }
            _userMessage.value = when {
                imported.isEmpty() -> UiMessage(R.string.message_import_failed)
                imported.size == 1 -> UiMessage(R.string.message_import_success_single)
                else -> UiMessage(R.string.message_import_success, listOf(imported.size))
            }
        }
    }

    /**
     * クロップ済みの1枚を無題の壁紙として登録する。
     * Photo Picker で1枚だけ選択されたときは（従来どおり）クロップ画面を
     * 経由するため、こちらの経路で保存される。
     */
    fun addCroppedWallpaper(imageUri: String) {
        viewModelScope.launch {
            repository.insert(Wallpaper(title = "", imageUri = imageUri))
            _userMessage.value = UiMessage(R.string.message_import_success_single)
        }
    }

    fun deleteWallpaper(wallpaper: Wallpaper) {
        viewModelScope.launch {
            try {
                // Delete the cropped image file from internal storage if it exists
                WallpaperStorage.deleteIfExists(getApplication(), wallpaper.imageUri)
                repository.delete(wallpaper)
            } catch (e: Exception) {
                e.printStackTrace()
                _userMessage.value = UiMessage(R.string.message_delete_failed)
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
                    UiMessage(R.string.message_wallpaper_set_success)
                } else {
                    UiMessage(R.string.message_image_load_failed)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                val localized = e.localizedMessage
                    ?: getApplication<SetWallpaperApp>().getString(R.string.message_unknown_error)
                _userMessage.value = UiMessage(
                    R.string.message_wallpaper_set_failed,
                    listOf(localized)
                )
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
