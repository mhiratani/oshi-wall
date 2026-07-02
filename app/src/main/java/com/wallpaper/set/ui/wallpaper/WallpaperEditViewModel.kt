package com.hilamalu.oshiwall.ui.wallpaper

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperImporter
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Wallpaper
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


data class WallpaperEditUiState(
    val id: Long = 0,
    val title: String = "",
    /** クロップ後 JPG のファイル名（プレビュー・保存対象）。 */
    val imageUri: String = "",
    /** 元画像のファイル名（再クロップのソース）。null はレガシー（元画像なし）。 */
    val originalUri: String? = null,
    /** クロップ矩形の正規化情報（JSON）。null は未設定。 */
    val cropData: String? = null,
    val isLoading: Boolean = false,
    val isSaved: Boolean = false
)

class WallpaperEditViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as SetWallpaperApp).wallpaperRepository

    private val _uiState = MutableStateFlow(WallpaperEditUiState())
    val uiState: StateFlow<WallpaperEditUiState> = _uiState.asStateFlow()

    // The image uri currently persisted in the DB for this wallpaper. Its file
    // must never be deleted before save(): the user may still back out of the
    // edit (e.g. after re-cropping), and the DB row would point at a dead file.
    private var persistedImageUri: String = ""

    // 永続化済みの元画像ファイル名。差し替え時に「まだ DB に保存されていない元画像」
    // だけを掃除し、永続化済みの元画像は save() まで温存するために使う。
    private var persistedOriginalUri: String? = null

    fun loadWallpaper(id: Long) {
        if (id <= 0) return
        viewModelScope.launch {
            val wallpaper = repository.getById(id)
            if (wallpaper != null) {
                persistedImageUri = wallpaper.imageUri
                persistedOriginalUri = wallpaper.originalUri

                _uiState.value = WallpaperEditUiState(

                    id = wallpaper.id,
                    title = wallpaper.title,
                    imageUri = wallpaper.imageUri,
                    originalUri = wallpaper.originalUri,
                    cropData = wallpaper.cropData
                )
            }
        }
    }

    fun updateTitle(title: String) {
        _uiState.value = _uiState.value.copy(title = title)
    }

    /**
     * 画像を差し替える（新規追加・既存の画像変更とも）。Photo Picker の一時 URI を
     * その場で内部へ取り込み（元画像コピー＋センタークロップ JPG＋cropData を生成）、
     * 結果を UI 状態に反映する。取り込み後の位置調整は「クロップし直す」で行う。
     * これによりクロップ画面には常に内部の元画像だけが渡る。
     *
     * @param onImported 取り込み結果を UI に伝えるコールバック（成否）。
     */
    fun importPickedImage(source: Uri, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val context = getApplication<SetWallpaperApp>()
            val screenAspectRatio = getDeviceAspectRatio(context)
            val imported = withContext(Dispatchers.IO) {
                WallpaperImporter.importWithCenterCrop(context, source, screenAspectRatio)
            }
            if (imported != null) {
                // 差し替え前の未保存ファイル（永続化前）は掃除する。
                val old = _uiState.value
                if (old.imageUri.isNotBlank() && old.imageUri != persistedImageUri) {
                    WallpaperStorage.deleteIfExists(context, old.imageUri)
                }
                val oldOriginal = old.originalUri
                if (!oldOriginal.isNullOrBlank() && oldOriginal != persistedOriginalUri) {
                    WallpaperStorage.deleteIfExists(context, oldOriginal)
                }
                _uiState.value = old.copy(
                    imageUri = imported.croppedUri,
                    originalUri = imported.originalUri,
                    cropData = imported.cropData.toJson()
                )
            }
            onResult(imported != null)
        }
    }

    /**
     * クロップ画面から戻ってきたときの更新。クロップ後 JPG・クロップ情報を
     * 差し替える（元画像 originalUri は不変）。差し替え前の未保存クロップ後 JPG は
     * 削除する（永続化済みのファイルは save() まで温存）。
     */
    fun updateCropResult(croppedUri: String, originalUri: String, cropData: String?) {

        val oldUri = _uiState.value.imageUri
        if (oldUri.isNotBlank() && oldUri != croppedUri && oldUri != persistedImageUri) {
            WallpaperStorage.deleteIfExists(getApplication(), oldUri)
        }
        _uiState.value = _uiState.value.copy(
            imageUri = croppedUri,
            originalUri = originalUri,
            cropData = cropData
        )
    }

    fun save() {
        // Title is optional: an empty string is stored as-is and the UI hides
        // it wherever blank (thumbnails carry the identification instead).
        val state = _uiState.value.let { it.copy(title = it.title.trim()) }
        if (state.imageUri.isBlank()) return

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true)
            if (state.id == 0L) {
                repository.insert(
                    Wallpaper(
                        title = state.title,
                        imageUri = state.imageUri,
                        originalUri = state.originalUri,
                        cropData = state.cropData
                    )
                )
            } else {
                // If image changed during edit, delete the old cropped file from
                // the DB record. 元画像も差し替わった場合のみ旧元画像を削除する。
                val existingWallpaper = repository.getById(state.id)
                if (existingWallpaper != null) {
                    if (existingWallpaper.imageUri != state.imageUri) {
                        WallpaperStorage.deleteIfExists(getApplication(), existingWallpaper.imageUri)
                    }
                    val oldOriginal = existingWallpaper.originalUri
                    if (!oldOriginal.isNullOrBlank() && oldOriginal != state.originalUri) {
                        WallpaperStorage.deleteIfExists(getApplication(), oldOriginal)
                    }
                }
                repository.update(
                    Wallpaper(
                        id = state.id,
                        title = state.title,
                        imageUri = state.imageUri,
                        originalUri = state.originalUri,
                        cropData = state.cropData
                    )
                )
            }
            _uiState.value = _uiState.value.copy(isLoading = false, isSaved = true)
        }
    }
}
