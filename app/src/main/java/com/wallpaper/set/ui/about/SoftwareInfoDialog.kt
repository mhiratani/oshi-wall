package com.hilamalu.oshiwall.ui.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hilamalu.oshiwall.BuildConfig
import com.hilamalu.oshiwall.R

/**
 * トップバーのインフォアイコンから開くソフトウェア情報ダイアログ。
 * 現在バージョンの表示と、「オープンソースライセンス」「更新履歴」への入口。
 * メニューの見た目は WallpaperActionDialog と同じ縦並びテキスト方式。
 */
@Composable
fun SoftwareInfoDialog(
    onDismiss: () -> Unit,
    onShowLicenses: () -> Unit,
    onShowVersionHistory: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.software_info_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(
                        R.string.software_info_version, BuildConfig.VERSION_NAME
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = stringResource(R.string.software_info_licenses),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onShowLicenses)
                        .padding(vertical = 16.dp)
                )
                Text(
                    text = stringResource(R.string.software_info_version_history),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onShowVersionHistory)
                        .padding(vertical = 16.dp)
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        }
    )
}
