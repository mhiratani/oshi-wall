package com.hilamalu.oshiwall.ui.wallpaper

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hilamalu.oshiwall.SetWallpaperApp
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Wallpaper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WallpaperEditUiState(
    val id: Long = 0,
    val title: String = "",
    val imageUri: String = "",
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

    fun loadWallpaper(id: Long) {
        if (id <= 0) return
        viewModelScope.launch {
            val wallpaper = repository.getById(id)
            if (wallpaper != null) {
                persistedImageUri = wallpaper.imageUri
                _uiState.value = WallpaperEditUiState(
                    id = wallpaper.id,
                    title = wallpaper.title,
                    imageUri = wallpaper.imageUri
                )
            }
        }
    }

    fun updateTitle(title: String) {
        _uiState.value = _uiState.value.copy(title = title)
    }

    fun updateImageUri(uri: String) {
        val oldUri = _uiState.value.imageUri
        // Delete the previous (unsaved) cropped file when it's replaced.
        // The persisted file is left alone; save() deletes it once the new
        // image is actually committed to the DB.
        if (oldUri.isNotBlank() && oldUri != uri && oldUri != persistedImageUri) {
            WallpaperStorage.deleteIfExists(getApplication(), oldUri)
        }
        _uiState.value = _uiState.value.copy(imageUri = uri)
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
                    Wallpaper(title = state.title, imageUri = state.imageUri)
                )
            } else {
                // If image changed during edit, delete the old file from DB record
                val existingWallpaper = repository.getById(state.id)
                if (existingWallpaper != null && existingWallpaper.imageUri != state.imageUri) {
                    WallpaperStorage.deleteIfExists(getApplication(), existingWallpaper.imageUri)
                }
                repository.update(
                    Wallpaper(id = state.id, title = state.title, imageUri = state.imageUri)
                )
            }
            _uiState.value = _uiState.value.copy(isLoading = false, isSaved = true)
        }
    }
}
