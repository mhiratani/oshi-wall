package com.hilamalu.oshiwall.ui.about

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hilamalu.oshiwall.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 1 リリース分のノート。ソースは fastlane のローカライズ済みチェンジログで、
 * ビルド時に assets/changelogs/<locale>/<版>.txt として取り込まれる。版はストアに出したときの
 * versionName の「メジャー.マイナー」（例: 1.1）。versionCode はコミットの数なので名前に使わない
 * （開発と配布のルール 3章）
 * （app/build.gradle.kts の generateReleaseNotesAssets 参照）。
 */
private data class ReleaseNote(
    /** ファイル名の版（例: "1.0"）。並べ替えとリストのキーに使う。 */
    val version: String,
    /** 1行目（例: "Oshi Wall v0.0.5 — クロップの表示ズレを修正"）。 */
    val heading: String,
    /** 2行目以降の本文。 */
    val body: String
)

/**
 * 過去の全リリースノートを新しい順に表示する更新履歴ダイアログ。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionHistoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val notes by produceState<List<ReleaseNote>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { loadReleaseNotes(context) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 8.dp),
            shape = MaterialTheme.shapes.large
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.software_info_version_history)) },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.common_close)
                                )
                            }
                        }
                    )
                }
            ) { padding ->
                val loaded = notes
                if (loaded.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        contentAlignment = Alignment.Center
                    ) {
                        // 読込中 or 履歴なし。どちらも一瞬〜即時なので空表示文言で兼ねる。
                        if (loaded != null) {
                            Text(
                                text = stringResource(R.string.version_history_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
                    ) {
                        items(loaded, key = { it.version }) { note ->
                            Text(
                                text = note.heading,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            if (note.body.isNotBlank()) {
                                Text(
                                    text = note.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (note != loaded.last()) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * assets/changelogs から現在ロケールに合うリリースノートを新しい順で読み込む。
 * ロケールは言語コードの前方一致（ja→ja-JP, es→es-419）で選び、
 * 見つからなければ en-US、それもなければ最初のディレクトリにフォールバック。
 */
private fun loadReleaseNotes(context: Context): List<ReleaseNote> {
    val assets = context.assets
    val localeDirs = runCatching { assets.list("changelogs")?.toList() }
        .getOrNull().orEmpty()
    if (localeDirs.isEmpty()) return emptyList()

    val language = context.resources.configuration.locales[0].language
    val dir = localeDirs.firstOrNull { it.substringBefore('-') == language }
        ?: localeDirs.firstOrNull { it == "en-US" }
        ?: localeDirs.sorted().first()

    val files = runCatching { assets.list("changelogs/$dir")?.toList() }
        .getOrNull().orEmpty()
    return files
        .mapNotNull { name ->
            val version = name.removeSuffix(".txt")
            versionParts(version)?.let { Triple(version, it, name) }
        }
        .sortedWith { a, b -> compareVersions(b.second, a.second) }
        .mapNotNull { (version, _, name) ->
            runCatching {
                val text = assets.open("changelogs/$dir/$name")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
                val heading = text.lineSequence().firstOrNull().orEmpty()
                val body = text.lineSequence().drop(1).joinToString("\n").trim()
                ReleaseNote(version = version, heading = heading, body = body)
            }.getOrNull()
        }
}

/** "1.0" や "0.0.5" を数の並びにする。数でない部分があれば null。 */
private fun versionParts(version: String): List<Int>? =
    version.split('.').map { it.toIntOrNull() ?: return null }

/** 版を前の桁から比べる。桁が足りない方は 0 とみなす（1.0 と 1.0.0 は同じ）。 */
private fun compareVersions(a: List<Int>, b: List<Int>): Int {
    for (i in 0 until maxOf(a.size, b.size)) {
        val c = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}
