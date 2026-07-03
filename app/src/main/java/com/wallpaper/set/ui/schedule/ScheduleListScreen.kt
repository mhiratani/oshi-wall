package com.hilamalu.oshiwall.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.WallpaperStorage
import com.hilamalu.oshiwall.ui.common.thumbnailAlignment
import com.hilamalu.oshiwall.data.model.DayOfWeek
import com.hilamalu.oshiwall.data.model.Schedule
import com.hilamalu.oshiwall.data.model.TriggerType
import com.hilamalu.oshiwall.data.model.WallpaperTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleListScreen(
    onAddSchedule: (Int) -> Unit,
    onEditSchedule: (Long) -> Unit,
    viewModel: ScheduleListViewModel = viewModel()
) {
    val schedulesWithWallpaper by viewModel.schedulesWithWallpaper.collectAsState()
    var showDeleteDialog by remember { mutableStateOf<Schedule?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.schedule_list_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                expandedHeight = 48.dp
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.schedule_list_add_schedule)
                )
            }
        }
    ) { paddingValues ->
        if (schedulesWithWallpaper.isEmpty()) {
            EmptyScheduleContent(modifier = Modifier.padding(paddingValues))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Spacer(modifier = Modifier.height(8.dp)) }
                items(schedulesWithWallpaper, key = { it.schedule.id }) { item ->
                    ScheduleItem(
                        scheduleWithWallpaper = item,
                        onToggle = { viewModel.toggleEnabled(item.schedule) },
                        onTap = { onEditSchedule(item.schedule.id) },
                        onDelete = { showDeleteDialog = item.schedule }
                    )
                }
                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }

    if (showAddDialog) {
        TriggerTypeDialog(
            onDismiss = { showAddDialog = false },
            onSelect = { triggerType ->
                showAddDialog = false
                onAddSchedule(triggerType)
            }
        )
    }

    showDeleteDialog?.let { schedule ->
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text(stringResource(R.string.schedule_list_delete_title)) },
            text = { Text(stringResource(R.string.schedule_list_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSchedule(schedule)
                        showDeleteDialog = null
                    }
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

/**
 * 「切替タイミングを追加」で最初に出す、トリガー種別（時刻指定 / 画面オフ時）の
 * 選択ダイアログ。壁紙一覧の複数選択から直接スケジュール追加へ入る導線でも
 * 同じものを使い回す。
 */
@Composable
fun TriggerTypeDialog(
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.schedule_add_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TriggerType.entries.forEach { type ->
                    OutlinedButton(
                        onClick = { onSelect(type.value) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (type == TriggerType.SCREEN_OFF)
                                Icons.Default.LockClock else Icons.Default.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(type.labelRes))
                    }
                }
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
private fun EmptyScheduleContent(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Alarm,
                contentDescription = null,
                modifier = Modifier.padding(bottom = 16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = stringResource(R.string.schedule_list_empty),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleItem(
    scheduleWithWallpaper: ScheduleWithWallpaper,
    onToggle: () -> Unit,
    onTap: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val schedule = scheduleWithWallpaper.schedule
    val wallpaper = scheduleWithWallpaper.wallpaper
    val wallpaperCount = scheduleWithWallpaper.wallpaperCount
    val days = DayOfWeek.fromBitmask(schedule.daysOfWeek)
    val target = WallpaperTarget.fromValue(schedule.wallpaperTarget)
    val isScreenOff = schedule.triggerType == TriggerType.SCREEN_OFF.value

    Card(
        onClick = onTap,
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (schedule.isEnabled)
                MaterialTheme.colorScheme.surface
            else
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Wallpaper thumbnail
            if (wallpaper != null) {
                AsyncImage(
                    model = WallpaperStorage.resolveUri(context, wallpaper.imageUri),
                    contentDescription = wallpaper.title.ifBlank { null },
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                    alignment = wallpaper.thumbnailAlignment()
                )
                Spacer(modifier = Modifier.width(12.dp))
            }

            // Time and info
            Column(modifier = Modifier.weight(1f)) {
                if (isScreenOff) {
                    // Screen-off schedules have no time/day; show a trigger label.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LockClock,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = if (schedule.isEnabled)
                                MaterialTheme.colorScheme.onSurface
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.schedule_list_screen_off),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (schedule.isEnabled)
                                MaterialTheme.colorScheme.onSurface
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    }
                } else {
                    // Time display
                    Text(
                        text = String.format("%02d:%02d", schedule.hour, schedule.minute),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 32.sp
                        ),
                        color = if (schedule.isEnabled)
                            MaterialTheme.colorScheme.onSurface
                        else
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )

                    // Days
                    if (days.isNotEmpty()) {
                        // Resolve each short label with stringResource() outside of
                        // the joinToString lambda, since stringResource() is a
                        // @Composable function and cannot be invoked inside a
                        // non-composable lambda.
                        val sortedShortDays = days.sortedBy { it.ordinal }
                            .map { stringResource(it.shortLabelRes) }
                            .joinToString(" ")
                        Text(
                            text = sortedShortDays,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (schedule.isEnabled)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.schedule_list_everyday),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }

                // Wallpaper name (or shuffle indicator) + target. Titles are
                // optional; an untitled wallpaper shows the target label alone
                // (the thumbnail already identifies the image).
                Row {
                    val nameText = when {
                        wallpaperCount > 1 ->
                            stringResource(R.string.schedule_list_shuffle, wallpaperCount)
                        wallpaper != null -> wallpaper.title
                        else -> stringResource(R.string.schedule_list_no_wallpaper)
                    }
                    if (nameText.isNotBlank()) {
                        Text(
                            text = nameText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                    Text(
                        text = if (nameText.isNotBlank())
                            " · ${stringResource(target.labelRes)}"
                        else
                            stringResource(target.labelRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )
                }
            }

            // Delete button
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.common_delete),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                )
            }

            // Toggle
            Switch(
                checked = schedule.isEnabled,
                onCheckedChange = { onToggle() }
            )
        }
    }
}
