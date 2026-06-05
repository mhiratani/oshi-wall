package com.wallpaper.set.ui.backup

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
import androidx.compose.ui.unit.dp
import com.wallpaper.set.data.backup.BackupManager
import kotlinx.coroutines.launch

/**
 * Dialog opened from the gear icon. Lets the user back up everything to a
 * single file (default name carries a timestamp so multiple generations
 * accumulate naturally) or restore (洗替) from a previously saved file.
 *
 * The destination / source are chosen with SAF so cloud locations such as
 * Google Drive are picked up automatically when "次から開く: ドライブ" is set.
 */
@Composable
fun BackupRestoreDialog(
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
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
                    onMessage("バックアップを保存しました（壁紙 ${result.wallpaperCount} 件 / スケジュール ${result.scheduleCount} 件）")
                is BackupManager.BackupResult.Failure ->
                    onMessage("バックアップに失敗しました: ${result.message}")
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
        title = { Text("バックアップ / 復元") },
        text = {
            Column {
                Text(
                    text = "壁紙画像とスケジュールをまとめて 1 ファイルに保存します。" +
                        "保存先に Google ドライブを選べば、そのままクラウドへバックアップできます。",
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
                ) { Text("バックアップを作成") }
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
                ) { Text("バックアップから復元（洗替）") }

                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text(
                            text = "処理中…",
                            modifier = Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("閉じる") }
        }
    )

    // Confirm-then-restore. Restore is destructive, so always pause for an
    // explicit confirmation dialog before touching the database.
    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingRestoreUri = null },
            title = { Text("復元の確認") },
            text = {
                Text(
                    "現在の壁紙とスケジュールはすべて削除され、" +
                        "バックアップファイルの内容で置き換えられます。実行しますか？"
                )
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
                                    onMessage("復元しました（壁紙 ${result.wallpaperCount} 件 / スケジュール ${result.scheduleCount} 件）")
                                is BackupManager.RestoreResult.Failure ->
                                    onMessage("復元に失敗しました: ${result.message}")
                            }
                            onDismiss()
                        }
                    }
                ) { Text("洗替を実行") }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = { pendingRestoreUri = null }
                ) { Text("キャンセル") }
            }
        )
    }
}
