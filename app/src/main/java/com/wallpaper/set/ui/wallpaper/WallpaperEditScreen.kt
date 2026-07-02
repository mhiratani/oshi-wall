package com.hilamalu.oshiwall.ui.wallpaper

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.CropData

/**
 * クロップ画面を開くために必要な入力。編集画面のローカル状態として保持する。
 * ソースは常に内部保存済みの元画像（[originalUri]）。
 *
 * @param source 元画像の `file://` URI（文字列）
 * @param originalUri 元画像のファイル名（クロップ結果に引き継ぐ）
 * @param initialCropData 前回のクロップ矩形（JSON）。復元表示に使う。
 */
private data class PendingCrop(
    val source: String,
    val originalUri: String,
    val initialCropData: String? = null
)


@OptIn(ExperimentalMaterial3Api::class)

@Composable
fun WallpaperEditScreen(
    wallpaperId: Long = 0,
    onNavigateBack: () -> Unit,
    viewModel: WallpaperEditViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    // 「クロップし直す」で開くクロップ画面の入力。ソースは常に内部の元画像。
    var pendingCrop by remember { mutableStateOf<PendingCrop?>(null) }

    LaunchedEffect(wallpaperId) {
        viewModel.loadWallpaper(wallpaperId)
    }

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    // Photo Picker: Google フォト等のクラウドメディアも選択可能。
    // 選択したら即座に内部へ取り込む（元画像コピー＋センタークロップ JPG＋cropData）。
    // ここではクロップ画面を挟まず、位置調整は「クロップし直す」で行う。
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { viewModel.importPickedImage(it) }
    }

    // Show crop screen as a full-screen overlay if we have a pending crop
    val crop = pendingCrop
    if (crop != null) {
        ImageCropScreen(
            imageUri = crop.source,
            originalUri = crop.originalUri,
            initialCropData = CropData.fromJsonOrNull(crop.initialCropData),
            onCropComplete = { result ->
                viewModel.updateCropResult(
                    croppedUri = result.croppedUri,
                    originalUri = result.originalUri,
                    cropData = result.cropData.toJson()
                )
                pendingCrop = null
            },
            onCancel = {
                pendingCrop = null
            }
        )
        return
    }



    val isEditing = wallpaperId > 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (isEditing) R.string.wallpaper_edit_title_edit
                            else R.string.wallpaper_edit_title_add
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                expandedHeight = 48.dp
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            // Image preview / picker - use remaining space after title and save button
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable { imagePickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    ) }
            ) {
                if (uiState.imageUri.isNotBlank()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = WallpaperStorage.resolveUri(context, uiState.imageUri),
                            contentDescription = stringResource(R.string.wallpaper_edit_preview_description),
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(MaterialTheme.shapes.medium),
                            contentScale = ContentScale.Crop
                        )
                        // 現在の画像をクロップし直すボタン。ソースは常に元画像
                        // (originalUri)。通常フローでは取り込み時に必ず元画像を保持し、
                        // レガシー行も初回起動の一括処理で元画像化されるため originalUri は
                        // 存在する。万一 null の場合はクロップ済み JPG をソースに
                        // フォールバックする（それが新たな元画像扱いになる）。
                        FilledTonalIconButton(
                            onClick = {
                                val original = uiState.originalUri
                                pendingCrop = if (!original.isNullOrBlank()) {
                                    PendingCrop(
                                        source = WallpaperStorage
                                            .resolveUri(context, original).toString(),
                                        originalUri = original,
                                        initialCropData = uiState.cropData
                                    )
                                } else {
                                    PendingCrop(
                                        source = WallpaperStorage
                                            .resolveUri(context, uiState.imageUri).toString(),
                                        originalUri = uiState.imageUri
                                    )
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp)
                        ) {
                            Icon(
                                Icons.Default.Crop,
                                contentDescription = stringResource(R.string.wallpaper_edit_crop)
                            )
                        }

                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.wallpaper_edit_pick_image),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Title input
            OutlinedTextField(
                value = uiState.title,
                onValueChange = { viewModel.updateTitle(it) },
                label = { Text(stringResource(R.string.wallpaper_edit_label_title)) },
                placeholder = { Text(stringResource(R.string.wallpaper_edit_placeholder_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Save button
            Button(
                onClick = { viewModel.save() },
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.imageUri.isNotBlank() && !uiState.isLoading
            ) {
                Text(
                    stringResource(
                        if (isEditing) R.string.common_update
                        else R.string.common_save
                    )
                )
            }
        }
    }
}
