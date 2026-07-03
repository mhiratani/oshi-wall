package com.hilamalu.oshiwall.ui.schedule

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.data.model.DayOfWeek
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.data.model.WallpaperTarget
import com.hilamalu.oshiwall.ui.common.resolve
import com.hilamalu.oshiwall.ui.common.thumbnailAlignment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditScreen(
    scheduleId: Long = 0,
    initialTriggerType: Int = 0,
    initialSelectedWallpaperIds: Set<Long> = emptySet(),
    onNavigateBack: () -> Unit,
    viewModel: ScheduleEditViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val wallpapers by viewModel.wallpapers.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(scheduleId) {
        viewModel.loadSchedule(scheduleId)
        // For a new schedule, apply the trigger type chosen in the add dialog.
        viewModel.initTriggerType(initialTriggerType)
        // ...and any wallpapers already selected on the wallpaper list screen.
        viewModel.initSelectedWallpaperIds(initialSelectedWallpaperIds)
    }

    val isScreenOff = uiState.triggerType == TriggerType.SCREEN_OFF.value

    // Best-effort POST_NOTIFICATIONS request (API 33+) so the foreground-service
    // notification can be shown. The service still runs without it.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.save() }

    val onSaveClick: () -> Unit = {
        if (isScreenOff &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.save()
        }
    }

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    val isEditing = scheduleId > 0

    // Surface save/delete/load failures to the user instead of crashing.
    // Resolve the UiMessage to a localized string while still in composition.
    val snackbarHostState = remember { SnackbarHostState() }
    val resolvedError = uiState.errorMessage?.resolve()
    LaunchedEffect(uiState.errorMessage) {
        if (resolvedError != null) {
            snackbarHostState.showSnackbar(resolvedError)
            viewModel.dismissError()
        }
    }

    // Exact alarm permission dialog
    if (uiState.needsExactAlarmPermission) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissPermissionDialog() },
            title = { Text(stringResource(R.string.schedule_edit_permission_title)) },
            text = {
                Text(stringResource(R.string.schedule_edit_permission_message))
            },
            confirmButton = {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                    viewModel.dismissPermissionDialog()
                }) {
                    Text(stringResource(R.string.schedule_edit_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPermissionDialog() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (isEditing) R.string.schedule_edit_title_edit
                            else R.string.schedule_edit_title_add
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
                actions = {
                    if (isEditing) {
                        IconButton(onClick = { viewModel.delete() }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.common_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isScreenOff) {
                // Screen-off schedules have no time/day; explain the behaviour and
                // the persistent notification this entails.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Text(
                        text = stringResource(R.string.schedule_edit_screen_off_description),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            } else {
                // Digital time display; tapping opens the analog picker in a
                // dialog so the whole form fits on screen without scrolling.
                // For a new schedule the picker opens right away, since choosing
                // the time is the first thing to do.
                var showTimePicker by remember { mutableStateOf(!isEditing) }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = { showTimePicker = true },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "%02d".format(uiState.hour),
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.displayLarge,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    Surface(
                        onClick = { showTimePicker = true },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "%02d".format(uiState.minute),
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                }

                if (showTimePicker) {
                    // State is created fresh each time the dialog opens, so it
                    // always starts from the currently saved time and Cancel
                    // discards any in-dialog changes.
                    val timePickerState = rememberTimePickerState(
                        initialHour = uiState.hour,
                        initialMinute = uiState.minute,
                        is24Hour = true
                    )
                    AlertDialog(
                        onDismissRequest = { showTimePicker = false },
                        title = { Text(stringResource(R.string.schedule_edit_select_time)) },
                        text = { TimePicker(state = timePickerState) },
                        confirmButton = {
                            TextButton(onClick = {
                                viewModel.updateHour(timePickerState.hour)
                                viewModel.updateMinute(timePickerState.minute)
                                showTimePicker = false
                            }) {
                                Text(stringResource(R.string.common_ok))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showTimePicker = false }) {
                                Text(stringResource(R.string.common_cancel))
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Day of week selection (alarm-style circular buttons)
                Text(
                    text = stringResource(R.string.schedule_edit_repeat),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DayOfWeek.entries.forEach { day ->
                        val isSelected = uiState.selectedDays.contains(day)
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            color = if (isSelected)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.surfaceVariant,
                            onClick = { viewModel.toggleDay(day) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(day.shortLabelRes),
                                    color = if (isSelected)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                if (uiState.selectedDays.isEmpty()) {
                    Text(
                        text = stringResource(R.string.schedule_edit_no_days_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Wallpaper target selection
            Text(
                text = stringResource(R.string.schedule_edit_target_label),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                WallpaperTarget.entries.forEachIndexed { index, target ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = WallpaperTarget.entries.size
                        ),
                        onClick = { viewModel.updateWallpaperTarget(target.value) },
                        selected = uiState.wallpaperTarget == target.value,
                        icon = {
                            if (uiState.wallpaperTarget == target.value) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    ) {
                        Text(stringResource(target.labelRes))
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Wallpaper selection (multi-select: 2+ wallpapers are shuffled)
            Text(
                text = stringResource(R.string.schedule_edit_select_wallpapers),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

            if (wallpapers.isEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Text(
                        text = stringResource(R.string.schedule_edit_no_wallpapers_registered),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val listState = rememberLazyListState()

                LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(wallpapers, key = { it.id }) { wallpaper ->
                        val isSelected = uiState.selectedWallpaperIds.contains(wallpaper.id)
                        Card(
                            modifier = Modifier
                                .width(100.dp)
                                .clickable { viewModel.toggleWallpaper(wallpaper.id) },
                            border = if (isSelected)
                                BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                            else
                                null,
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = if (isSelected) 4.dp else 1.dp
                            )
                        ) {
                            Column {
                                Box {
                                    AsyncImage(
                                        model = WallpaperStorage.resolveUri(context, wallpaper.imageUri),
                                        contentDescription = wallpaper.title.ifBlank { null },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                                        contentScale = ContentScale.Crop,
                                        alignment = wallpaper.thumbnailAlignment()
                                    )
                                    if (isSelected) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(24.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.schedule_edit_selected_check),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                // Title is optional; untitled wallpapers show
                                // the thumbnail only.
                                if (wallpaper.title.isNotBlank()) {
                                    Text(
                                        text = wallpaper.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(4.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalScrollIndicator(
                    listState = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                )

                val selectedCount = uiState.selectedWallpaperIds.size
                Text(
                    text = when {
                        selectedCount == 0 ->
                            stringResource(R.string.schedule_edit_select_at_least_one)
                        selectedCount == 1 ->
                            stringResource(R.string.schedule_edit_one_selected)
                        else ->
                            stringResource(R.string.schedule_edit_many_selected, selectedCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Save button
            Button(
                onClick = onSaveClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.selectedWallpaperIds.isNotEmpty() && !uiState.isLoading
            ) {
                Text(
                    stringResource(
                        if (isEditing) R.string.common_update
                        else R.string.common_save
                    )
                )
            }

            if (isEditing) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.delete() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(stringResource(R.string.schedule_edit_delete_this))
                }
            }
        }
    }
}

/**
 * 壁紙選択の横スクロールLazyRowの下に出す、横スクロール可能であることを示す
 * 簡易スクロールバー。Compose Foundationに標準のスクロールバーが無いため、
 * [LazyListState] から見えている割合・スクロール位置を概算してトラック内の
 * つまみの幅・位置に反映する。
 */
@Composable
private fun HorizontalScrollIndicator(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val progress by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalCount = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalCount == 0 || visibleItems.isEmpty()) {
                return@derivedStateOf 0f to 1f
            }
            val itemSizePx = visibleItems.first().size.toFloat()
            val visibleCount = (layoutInfo.viewportSize.width / itemSizePx).coerceAtLeast(1f)
            val thumbFraction = (visibleCount / totalCount).coerceIn(0.1f, 1f)
            val maxIndex = (totalCount - visibleCount).coerceAtLeast(0f)
            val currentIndex = listState.firstVisibleItemIndex +
                listState.firstVisibleItemScrollOffset / itemSizePx
            val scrollFraction = if (maxIndex > 0f) (currentIndex / maxIndex).coerceIn(0f, 1f) else 0f
            scrollFraction to thumbFraction
        }
    }
    val (scrollFraction, thumbFraction) = progress

    // 全アイテムが収まっていて実際にはスクロール不要なら表示しない。
    if (thumbFraction >= 1f) return

    val before = scrollFraction * (1f - thumbFraction)
    val after = (1f - thumbFraction - before).coerceAtLeast(0f)

    Row(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (before > 0f) Spacer(Modifier.weight(before))
        Box(
            Modifier
                .weight(thumbFraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        if (after > 0f) Spacer(Modifier.weight(after))
    }
}
