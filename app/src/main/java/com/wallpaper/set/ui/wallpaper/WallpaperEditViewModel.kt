package com.wallpaper.set.ui.wallpaper

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wallpaper.set.SetWallpaperApp
import com.wallpaper.set.data.model.Wallpaper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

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

    fun loadWallpaper(id: Long) {
        if (id <= 0) return
        viewModelScope.launch {
            val wallpaper = repository.getById(id)
            if (wallpaper != null) {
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
        // Delete old cropped file if it's an internal file and URI is changing
        if (oldUri.isNotBlank() && oldUri != uri) {
            deleteInternalFileIfExists(oldUri)
        }
        _uiState.value = _uiState.value.copy(imageUri = uri)
    }

    fun save() {
        val state = _uiState.value
        if (state.title.isBlank() || state.imageUri.isBlank()) return

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true)
            if (state.id == 0L) {
                repository.insert(
                    Wallpaper(title = state.title, imageUri = state.imageUri)
                )
            } else {
                // If image URI changed during edit, delete the old file from DB record
                val existingWallpaper = repository.getById(state.id)
                if (existingWallpaper != null && existingWallpaper.imageUri != state.imageUri) {
                    deleteInternalFileIfExists(existingWallpaper.imageUri)
                }
                repository.update(
                    Wallpaper(id = state.id, title = state.title, imageUri = state.imageUri)
                )
            }
            _uiState.value = _uiState.value.copy(isLoading = false, isSaved = true)
        }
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
