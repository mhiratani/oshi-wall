package com.hilamalu.oshiwall.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.data.backup.BackupManager
import com.hilamalu.oshiwall.ui.common.UiMessage
import kotlinx.coroutines.launch

/**
 * Dialog opened from the gear icon. Lets the user back up everything to a
 * single file (default name carries a timestamp so multiple generations
 * accumulate naturally) or restore (洗替) from a previously saved file.
 *
 * The destination / source are chosen with SAF so cloud locations such as
 * Google Drive are picked up automatically when the user navigates there.
 *
 * Messages are emitted as [UiMessage] (string-resource ID + args) so the
 * caller can render them in the active locale.
 */
@Composable
fun BackupRestoreDialog(
    onDismiss: () -> Unit,
    onMessage: (UiMessage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    // SAF launcher: pick destination for backup (CreateDocument)
    val createLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupManager.FILE_MIME_TYPE)
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val result = BackupManager.createBackup(context, uri)
            busy = false
            when (result) {
                is BackupManager.BackupResult.Success ->
                    onMessage(
                        UiMessage(
                            R.string.message_backup_success,
                            listOf(result.wallpaperCount, result.scheduleCount)
                        )
                    )
                is BackupManager.BackupResult.Failure ->
                    onMessage(result.reason)
            }
            onDismiss()
        }
    }

    // SAF launcher: pick source for restore (OpenDocument).
    // We accept */* so files saved by older versions or renamed extensions
    // are still selectable; the manifest in the zip is the real validator.
    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingRestoreUri = uri
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.backup_dialog_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.backup_dialog_description),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (busy) return@Button
                        createLauncher.launch(BackupManager.defaultFileName())
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.backup_dialog_create)) }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (busy) return@OutlinedButton
                        // Most pickers ignore unknown MIME types; */* keeps the
                        // file selectable everywhere.
                        openLauncher.launch(arrayOf("*/*"))
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.backup_dialog_restore)) }

                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text(
                            text = stringResource(R.string.common_processing),
                            modifier = Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.common_close))
            }
        }
    )

    // Confirm-then-restore. Restore is destructive, so always pause for an
    // explicit confirmation dialog before touching the database.
    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingRestoreUri = null },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Text(stringResource(R.string.backup_restore_confirm_message))
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val result = BackupManager.restoreBackup(context, uri)
                            busy = false
                            pendingRestoreUri = null
                            when (result) {
                                is BackupManager.RestoreResult.Success ->
                                    onMessage(
                                        UiMessage(
                                            R.string.message_restore_success,
                                            listOf(result.wallpaperCount, result.scheduleCount)
                                        )
                                    )
                                is BackupManager.RestoreResult.Failure ->
                                    onMessage(result.reason)
                            }
                            onDismiss()
                        }
                    }
                ) { Text(stringResource(R.string.backup_restore_execute)) }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = { pendingRestoreUri = null }
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}
