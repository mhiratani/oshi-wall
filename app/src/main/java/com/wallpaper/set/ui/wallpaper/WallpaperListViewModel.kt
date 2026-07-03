package com.hilamalu.oshiwall.ui.wallpaper

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperApplier
import com.hilamalu.oshiwall.data.WallpaperImporter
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

    // ─── レイアウト表示モード（プレビュー/クロップ）の状態と永続化 ─────────
    // SharedPreferences に保存して、再起動後も最後に選んだモードを再現する。
    private val prefs = application.getSharedPreferences(
        PREFS_NAME, Context.MODE_PRIVATE
    )

    private val _layoutMode = MutableStateFlow(
        WallpaperLayoutMode.fromStorage(prefs.getString(KEY_LAYOUT_MODE, null))
    )
    val layoutMode: StateFlow<WallpaperLayoutMode> = _layoutMode.asStateFlow()

    /** プレビュー/クロップの表示モードを切り替えて永続化する。 */
    fun setLayoutMode(mode: WallpaperLayoutMode) {
        if (_layoutMode.value == mode) return
        _layoutMode.value = mode
        prefs.edit().putString(KEY_LAYOUT_MODE, mode.name).apply()
    }

    /** 現在のモードと逆のモードに切り替える便宜メソッド。 */
    fun toggleLayoutMode() {
        val next = when (_layoutMode.value) {
            WallpaperLayoutMode.PREVIEW -> WallpaperLayoutMode.CROP
            WallpaperLayoutMode.CROP -> WallpaperLayoutMode.PREVIEW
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
     * コピーする。このとき元画像を保持しつつ、デバイスのアスペクト比で
     * センタークロップした JPG を生成して保存する（3点保存）。
     * これにより壁紙適用時（左上基準）でも見た目がずれない。位置調整は
     * 取り込み後に編集画面の「クロップし直す」で非破壊に行える。
     */
    fun importWallpapers(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val context = getApplication<SetWallpaperApp>()
            val screenAspectRatio = getDeviceAspectRatio(context)
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    WallpaperImporter.importWithCenterCrop(context, uri, screenAspectRatio)
                }
            }
            imported.forEach { result ->
                repository.insert(
                    Wallpaper(
                        title = "",
                        imageUri = result.croppedUri,
                        originalUri = result.originalUri,
                        cropData = result.cropData.toJson()
                    )
                )
            }
            _userMessage.value = when {
                imported.isEmpty() -> UiMessage(R.string.message_import_failed)
                imported.size == 1 -> UiMessage(R.string.message_import_success_single)
                else -> UiMessage(R.string.message_import_success, listOf(imported.size))
            }
        }
    }

    /**
     * 単票選択フロー用: Photo Picker の一時 URI を内部の元画像としてコピーし、
     * クロップ画面に渡せる内部 URI（file://）とファイル名を返す。失敗時は null。
     * コピー後にクロップをキャンセルした場合、この元画像は孤児になるが起動時 GC で
     * 回収される。
     */
    fun prepareOriginalForCrop(source: Uri, onReady: (originalName: String?) -> Unit) {
        viewModelScope.launch {
            val context = getApplication<SetWallpaperApp>()
            val name = withContext(Dispatchers.IO) {
                WallpaperStorage.importOriginal(context, source)
            }
            onReady(name)
        }
    }

    /**
     * クロップ済みの1枚を無題の壁紙として登録する（単票選択→クロップ経由）。
     * 元画像・クロップ情報も併せて保持する。
     */
    fun addCroppedWallpaper(croppedUri: String, originalUri: String, cropData: String?) {
        viewModelScope.launch {
            repository.insert(
                Wallpaper(
                    title = "",
                    imageUri = croppedUri,
                    originalUri = originalUri,
                    cropData = cropData
                )
            )
            _userMessage.value = UiMessage(R.string.message_import_success_single)
        }
    }

    /**
     * 複数選択(長押しで開始)からの一括削除。1件のみの選択もこれで賄う。
     * DB削除を先に行うことで、途中で失敗しても「DBには無いのにファイルだけ
     * 消えている」孤立参照を作らない(逆順だとDB削除失敗時にそれが起こる)。
     * ファイル削除はブロッキングI/OなのでDispatchers.IOで行う。
     */
    fun deleteWallpapers(items: List<Wallpaper>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            try {
                repository.deleteMany(items)
                withContext(Dispatchers.IO) {
                    items.forEach { WallpaperStorage.deleteIfExists(getApplication(), it.imageUri) }
                }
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
