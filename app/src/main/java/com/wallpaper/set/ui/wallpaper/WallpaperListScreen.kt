package com.hilamalu.oshiwall.ui.wallpaper

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.Wallpaper
import com.hilamalu.oshiwall.data.model.WallpaperTarget
import com.hilamalu.oshiwall.ui.about.OssLicensesDialog
import com.hilamalu.oshiwall.ui.about.SoftwareInfoDialog
import com.hilamalu.oshiwall.ui.about.VersionHistoryDialog
import com.hilamalu.oshiwall.ui.backup.BackupRestoreDialog
import com.hilamalu.oshiwall.ui.common.SelectionCheckBadge
import com.hilamalu.oshiwall.ui.common.resolve
import com.hilamalu.oshiwall.ui.common.selectionBorder
import com.hilamalu.oshiwall.ui.common.selectionCardElevation
import com.hilamalu.oshiwall.ui.common.thumbnailAlignment
import com.hilamalu.oshiwall.ui.theme.KiwiMaru

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperListScreen(
    onEditWallpaper: (Long) -> Unit,
    selectedIds: Set<Long> = emptySet(),
    onSelectedIdsChange: (Set<Long>) -> Unit = {},
    onAddScheduleFromSelection: () -> Unit = {},
    viewModel: WallpaperListViewModel = viewModel()
) {
    val context = LocalContext.current
    val wallpapers by viewModel.wallpapers.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val isSettingWallpaper by viewModel.isSettingWallpaper.collectAsState()
    val layoutMode by viewModel.layoutMode.collectAsState()

    // 長押しで開始する複数選択。選択中はタップがトグルになり、トップバーの
    // グリッド切替アイコンの横にゴミ箱が出る（一括削除）。
    val isSelecting = selectedIds.isNotEmpty()
    val toggleSelection: (Long) -> Unit = { id ->
        onSelectedIdsChange(if (id in selectedIds) selectedIds - id else selectedIds + id)
    }

    // 選択中は端末の戻るボタンで一覧から抜けるのではなく、まず選択解除する。
    BackHandler(enabled = isSelecting) {
        onSelectedIdsChange(emptySet())
    }

    var showDeleteSelectedDialog by remember { mutableStateOf(false) }
    var showActionDialog by remember { mutableStateOf<Wallpaper?>(null) }
    var showTargetDialog by remember { mutableStateOf<Wallpaper?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }
    // ソフトウェア情報（インフォアイコン）と、そこから開くライセンス/更新履歴
    var showSoftwareInfoDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showVersionHistoryDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Photo Picker（複数選択可）。
    // - 1枚だけ選択: クロップ画面で構図を決めてから登録する。ソースは一時 URI を
    //   内部の元画像へコピーしたもの（クロップ画面には常に内部元画像を渡す）。
    // - 複数選択: WallpaperImporter でセンタークロップ一括登録。位置調整は
    //   後から編集画面の「クロップし直す」で行う。
    // pendingCrop が非 null の間は単票クロップ画面を表示する。
    var pendingCrop by remember { mutableStateOf<Pair<String, String>?>(null) } // (sourceUri, originalName)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.size == 1) {
            viewModel.prepareOriginalForCrop(uris.first()) { originalName ->
                if (originalName != null) {
                    val srcUri = WallpaperStorage
                        .resolveUri(context, originalName).toString()
                    pendingCrop = srcUri to originalName
                }
            }
        } else {
            viewModel.importWallpapers(uris)
        }
    }

    // 単票選択のクロップ画面（フルスクリーンモーダル）
    val crop = pendingCrop
    if (crop != null) {
        val (sourceUri, originalName) = crop
        ImageCropScreen(
            imageUri = sourceUri,
            originalUri = originalName,
            onCropComplete = { result ->
                viewModel.addCroppedWallpaper(
                    croppedUri = result.croppedUri,
                    originalUri = result.originalUri,
                    cropData = result.cropData.toJson()
                )
                pendingCrop = null
            },
            // キャンセル時: コピー済み元画像は起動時 GC で回収される。
            onCancel = { pendingCrop = null }
        )
        return
    }



    // Show snackbar when there's a user message. The message is a UiMessage
    // (string-res based) so resolution happens in the user's current locale.
    val resolvedUserMessage = userMessage?.resolve()
    LaunchedEffect(userMessage) {
        if (resolvedUserMessage != null) {
            snackbarHostState.showSnackbar(resolvedUserMessage)
            viewModel.clearMessage()
        }
    }

    // 複数選択中はヘッダーの背景/文字色を切り替えて、通常時と視覚的に区別する。
    val headerContainerColor = if (isSelecting)
        MaterialTheme.colorScheme.secondaryContainer
    else
        MaterialTheme.colorScheme.primaryContainer
    val headerContentColor = if (isSelecting)
        MaterialTheme.colorScheme.onSecondaryContainer
    else
        MaterialTheme.colorScheme.onPrimaryContainer

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (isSelecting) {
                        Text(
                            text = stringResource(
                                R.string.wallpaper_list_selected_count,
                                selectedIds.size
                            )
                        )
                    } else {
                        // ブランドワードマーク: 丸ゴシック(Kiwi Maru)で "Oshi Wall" を表示
                        Text(
                            text = "Oshi Wall",
                            fontFamily = KiwiMaru,
                            fontWeight = FontWeight.Medium,
                            fontSize = 24.sp
                        )
                    }
                },
                navigationIcon = {
                    // 複数選択中のみ、選択解除用の閉じるアイコンを出す。
                    if (isSelecting) {
                        IconButton(onClick = { onSelectedIdsChange(emptySet()) }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.wallpaper_list_cancel_selection)
                            )
                        }
                    }
                },
                actions = {
                    if (isSelecting) {
                        // 複数選択中は通常時のアクション（表示切替・設定・インフォ）を隠し、
                        // 選択に対して意味のある操作だけに絞ってユーザーの目線を誘導する。
                        IconButton(onClick = onAddScheduleFromSelection) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = stringResource(
                                    R.string.wallpaper_list_add_schedule_from_selection
                                )
                            )
                        }
                        IconButton(onClick = { showDeleteSelectedDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.wallpaper_list_delete_selected)
                            )
                        }
                    } else {
                        // 表示モード切替ボタン: 歯車の左に配置。
                        // プレビュー中は「クロップ」アイコン、クロップ中は「プレビュー」アイコンを出して、
                        // 押下後に切り替わる先のレイアウトを示す（永続化は ViewModel が担当）。
                        IconButton(onClick = { viewModel.toggleLayoutMode() }) {
                            when (layoutMode) {
                                WallpaperLayoutMode.PREVIEW -> Icon(
                                    imageVector = Icons.Filled.ViewModule,
                                    contentDescription = stringResource(R.string.wallpaper_list_switch_to_crop)
                                )
                                WallpaperLayoutMode.CROP -> Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ViewList,
                                    contentDescription = stringResource(R.string.wallpaper_list_switch_to_preview)
                                )
                            }
                        }
                        // Gear icon: opens the backup / restore dialog. Placed in
                        // the wallpaper list header because the user accesses
                        // backups by analogy with image import flows.
                        IconButton(onClick = { showBackupDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.wallpaper_list_backup_restore_action)
                            )
                        }
                        // インフォアイコン: ソフトウェア情報（ライセンス・更新履歴）を開く。
                        IconButton(onClick = { showSoftwareInfoDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.software_info_title)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = headerContainerColor,
                    titleContentColor = headerContentColor,
                    navigationIconContentColor = headerContentColor,
                    actionIconContentColor = headerContentColor
                ),
                expandedHeight = 48.dp
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                importLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.wallpaper_list_add_wallpaper)
                )
            }
        }
    ) { paddingValues ->
        if (wallpapers.isEmpty()) {
            EmptyWallpaperContent(modifier = Modifier.padding(paddingValues))
        } else {
            // 複数選択中はタップがトグルになり、そうでなければ従来どおり
            // アクション選択ダイアログを開く。ロングプレスは常に選択のトグル
            // （まだ選択中でなければそのまま選択開始）。
            val onTap: (Wallpaper) -> Unit = { wallpaper ->
                if (isSelecting) toggleSelection(wallpaper.id) else showActionDialog = wallpaper
            }
            val onLongPress: (Wallpaper) -> Unit = { wallpaper -> toggleSelection(wallpaper.id) }

            when (layoutMode) {
                WallpaperLayoutMode.PREVIEW -> {
                    WallpaperPreviewGrid(
                        wallpapers = wallpapers,
                        selectedIds = selectedIds,
                        onTap = onTap,
                        onLongPress = onLongPress,
                        modifier = Modifier.padding(paddingValues)
                    )
                }
                WallpaperLayoutMode.CROP -> {
                    WallpaperCropGrid(
                        wallpapers = wallpapers,
                        selectedIds = selectedIds,
                        onTap = onTap,
                        onLongPress = onLongPress,
                        modifier = Modifier.padding(paddingValues)
                    )
                }
            }
        }
    }

    // Bulk delete confirmation dialog (trash icon while selecting)
    if (showDeleteSelectedDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedDialog = false },
            title = { Text(stringResource(R.string.wallpaper_list_delete_title)) },
            text = {
                Text(
                    if (selectedIds.size == 1)
                        stringResource(R.string.wallpaper_list_delete_selected_message_one)
                    else
                        stringResource(
                            R.string.wallpaper_list_delete_selected_message,
                            selectedIds.size
                        )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteWallpapers(wallpapers.filter { it.id in selectedIds })
                        showDeleteSelectedDialog = false
                        onSelectedIdsChange(emptySet())
                    }
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Wallpaper action selection dialog (tap a wallpaper)
    showActionDialog?.let { wallpaper ->
        WallpaperActionDialog(
            title = wallpaper.title,
            imageUri = wallpaper.imageUri,
            thumbnailAlignment = wallpaper.thumbnailAlignment(),
            onDismiss = { showActionDialog = null },
            onEdit = {
                showActionDialog = null
                onEditWallpaper(wallpaper.id)
            },
            onSetWallpaper = {
                showActionDialog = null
                showTargetDialog = wallpaper
            }
        )
    }

    // Wallpaper target selection dialog
    showTargetDialog?.let { wallpaper ->
        WallpaperTargetDialog(
            onDismiss = { showTargetDialog = null },
            onConfirm = { target ->
                viewModel.setWallpaperNow(wallpaper, target)
                showTargetDialog = null
            }
        )
    }

    // Backup / restore dialog (gear icon)
    if (showBackupDialog) {
        BackupRestoreDialog(
            onDismiss = { showBackupDialog = false },
            onMessage = { msg -> viewModel.showMessage(msg) }
        )
    }

    // Software info dialog (info icon) → licenses / version history
    if (showSoftwareInfoDialog) {
        SoftwareInfoDialog(
            onDismiss = { showSoftwareInfoDialog = false },
            onShowLicenses = {
                showSoftwareInfoDialog = false
                showLicensesDialog = true
            },
            onShowVersionHistory = {
                showSoftwareInfoDialog = false
                showVersionHistoryDialog = true
            }
        )
    }
    if (showLicensesDialog) {
        OssLicensesDialog(onDismiss = { showLicensesDialog = false })
    }
    if (showVersionHistoryDialog) {
        VersionHistoryDialog(onDismiss = { showVersionHistoryDialog = false })
    }

    // Loading overlay while setting wallpaper
    if (isSettingWallpaper) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Text(
                    text = stringResource(R.string.wallpaper_list_setting_now),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
    }
}

/**
 * 壁紙タップ時に表示するアクション選択ダイアログ。
 * 「編集」「壁紙に設定する」のメニューを縦に並べる。
 * タイトル部はサムネイル＋タイトル（タイトルは任意なので空なら出さない）。
 */
@Composable
fun WallpaperActionDialog(
    title: String,
    imageUri: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onSetWallpaper: () -> Unit,
    thumbnailAlignment: Alignment = Alignment.Center
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = WallpaperStorage.resolveUri(context, imageUri),
                    contentDescription = title.ifBlank { null },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                    alignment = thumbnailAlignment
                )
                if (title.isNotBlank()) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.wallpaper_action_dialog_edit),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEdit)
                        .padding(vertical = 16.dp)
                )
                Text(
                    text = stringResource(R.string.wallpaper_action_dialog_set),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onSetWallpaper)
                        .padding(vertical = 16.dp)
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
fun WallpaperTargetDialog(
    onDismiss: () -> Unit,
    onConfirm: (WallpaperTarget) -> Unit
) {
    var selectedTarget by remember { mutableIntStateOf(2) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wallpaper_target_dialog_title)) },
        text = {
            Column {
                WallpaperTarget.entries.forEach { target ->
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTarget = target.value }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(
                            selected = selectedTarget == target.value,
                            onClick = { selectedTarget = target.value }
                        )
                        Text(
                            text = stringResource(target.labelRes),
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(WallpaperTarget.fromValue(selectedTarget)) }
            ) { Text(stringResource(R.string.wallpaper_target_dialog_set)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun EmptyWallpaperContent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Wallpaper,
                contentDescription = null,
                modifier = Modifier.padding(bottom = 16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = stringResource(R.string.wallpaper_list_empty),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * プレビュー表示。デバイス比サムネを2列・縦スクロールで並べるグリッド。
 * 列幅は [GridCells.Fixed] が画面幅ぴったりに均等割りするため、固定幅指定は不要。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WallpaperPreviewGrid(
    wallpapers: List<Wallpaper>,
    selectedIds: Set<Long>,
    onTap: (Wallpaper) -> Unit,
    onLongPress: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()

    LaunchedEffect(wallpapers.size) {
        if (wallpapers.isNotEmpty()) {
            gridState.animateScrollToItem(0)
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(wallpapers, key = { it.id }) { wallpaper ->
            WallpaperPreviewGridItem(
                wallpaper = wallpaper,
                isSelected = wallpaper.id in selectedIds,
                onTap = { onTap(wallpaper) },
                onLongPress = { onLongPress(wallpaper) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WallpaperPreviewGridItem(
    wallpaper: Wallpaper,
    isSelected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = LocalContext.current
    val deviceAspectRatio = remember { getDeviceAspectRatio(context) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectionBorder(isSelected)
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            ),
        elevation = selectionCardElevation(isSelected)
    ) {
        Box {
            // タイトルは任意項目になったためカード上には出さない（サムネイルのみ）。
            AsyncImage(
                model = WallpaperStorage.resolveUri(context, wallpaper.imageUri),
                contentDescription = wallpaper.title.ifBlank { null },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(deviceAspectRatio)
                    .clip(MaterialTheme.shapes.medium),
                contentScale = ContentScale.Crop
            )
            if (isSelected) {
                SelectionCheckBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
        }
    }
}

/**
 * クロップ表示。タイトルは任意項目になったため出さず、3列の正方形サムネグリッド。
 * - タップ → アクション選択ダイアログ（編集 / 壁紙に設定する）。複数選択中は選択のトグル。
 * - ロングプレス → 複数選択の開始/トグル
 */
@Composable
private fun WallpaperCropGrid(
    wallpapers: List<Wallpaper>,
    selectedIds: Set<Long>,
    onTap: (Wallpaper) -> Unit,
    onLongPress: (Wallpaper) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()

    LaunchedEffect(wallpapers.size) {
        if (wallpapers.isNotEmpty()) {
            gridState.animateScrollToItem(0)
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(wallpapers, key = { it.id }) { wallpaper ->
            WallpaperCropGridItem(
                wallpaper = wallpaper,
                isSelected = wallpaper.id in selectedIds,
                onTap = { onTap(wallpaper) },
                onLongPress = { onLongPress(wallpaper) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WallpaperCropGridItem(
    wallpaper: Wallpaper,
    isSelected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier
            .selectionBorder(isSelected)
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            ),
        elevation = selectionCardElevation(isSelected)
    ) {
        Box {
            AsyncImage(
                model = WallpaperStorage.resolveUri(context, wallpaper.imageUri),
                contentDescription = wallpaper.title.ifBlank { null },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(MaterialTheme.shapes.medium),
                contentScale = ContentScale.Crop,
                // 正方形サムネはどセンターではなく、検出した注目点（顔・被写体）を
                // 中心に寄せて切り抜く（未計算の間はセンター）。
                alignment = wallpaper.thumbnailAlignment()
            )
            if (isSelected) {
                SelectionCheckBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
        }
    }
}
