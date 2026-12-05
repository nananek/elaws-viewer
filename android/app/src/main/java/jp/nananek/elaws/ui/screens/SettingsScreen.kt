package jp.nananek.elaws.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import jp.nananek.elaws.BuildConfig
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.MergeStats
import jp.nananek.elaws.data.Session
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.PrimaryButton
import jp.nananek.elaws.ui.components.SecondaryButton
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun SettingsScreen(
    repository: ElawsRepository,
    session: Session,
    onNavigate: (String) -> Unit,
    onOpenSearch: (() -> Unit)? = null,
    onOpenTabs: (() -> Unit)? = null,
    onLogout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var backingUp by remember { mutableStateOf(false) }
    var mergeStats by remember { mutableStateOf<MergeStats?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            exporting = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val json = repository.exportBundleJson()
                withContext(Dispatchers.IO) { writeText(context, uri, json) }
                status = "エクスポートしました"
                error = null
            } catch (e: Exception) {
                error = e.message ?: "エクスポートに失敗しました"
            } finally {
                exporting = false
            }
        }
    }

    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) {
            importing = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { readText(context, uri) }
                    ?: throw IllegalStateException("ファイルを読み込めませんでした")
                mergeStats = repository.importBundleJson(text)
                status = "インポートしました"
                error = null
            } catch (e: Exception) {
                error = e.message ?: "インポートに失敗しました"
            } finally {
                importing = false
            }
        }
    }

    TopLevelScaffold(
        currentRoute = "settings",
        title = "設定",
        onNavigate = onNavigate,
        onOpenSearch = onOpenSearch,
        onOpenTabs = onOpenTabs,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ElawsCard {
                Column {
                    Text("アカウント", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LabelValue("ユーザー名", session.username)
                    Spacer(Modifier.height(8.dp))
                    LabelValue("サーバー", session.serverUrl)
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton(
                        text = "ログアウト",
                        onClick = onLogout,
                        icon = Icons.Outlined.Logout,
                    )
                }
            }

            if (status != null || error != null) {
                ElawsCard {
                    Text(
                        error ?: status.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (error != null) ElawsDanger else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            ElawsCard {
                Column {
                    Text("エクスポート", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "ハイライト・ブックマーク・タグ・フォルダ・法令一覧を JSON で保存します。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = if (exporting) "準備中…" else "JSON を書き出す",
                        onClick = {
                            exporting = true
                            error = null
                            status = null
                            createDocument.launch(
                                "elaws-annotations-${LocalDate.now()}.json",
                            )
                        },
                        enabled = !exporting,
                        icon = Icons.Outlined.Download,
                    )
                }
            }

            ElawsCard {
                Column {
                    Text("インポート", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "JSON を読み込み、既存データとマージします。同じ ID は updatedAt が新しい方を優先します。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(
                        text = if (importing) "マージ中…" else "JSON を読み込む",
                        onClick = {
                            importing = true
                            error = null
                            status = null
                            mergeStats = null
                            openDocument.launch(arrayOf("application/json", "text/json", "*/*"))
                        },
                        enabled = !importing,
                        icon = Icons.Outlined.Upload,
                    )
                    mergeStats?.let { stats ->
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(8.dp))
                        Text("マージ結果", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        MergeRow("ハイライト", stats.selections.created, stats.selections.updated, stats.selections.skipped)
                        MergeRow("ブックマーク", stats.bookmarks.created, stats.bookmarks.updated, stats.bookmarks.skipped)
                        MergeRow("タグ適用", stats.tags.created, stats.tags.updated, stats.tags.skipped)
                        MergeRow("フォルダ", stats.organizables.created, stats.organizables.updated, stats.organizables.skipped)
                        MergeRow("法令", stats.downloads.created, stats.downloads.updated, stats.downloads.skipped)
                        if (stats.errors.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "エラー ${stats.errors.size} 件",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ElawsDanger,
                            )
                        }
                    }
                }
            }

            ElawsCard {
                Column {
                    Text("バックアップ", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "サーバーは毎日 03:00 JST に SQLite のスナップショットを保存します。ここから手動でも実行できます。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(
                        text = if (backingUp) "実行中…" else "今すぐバックアップ",
                        onClick = {
                            backingUp = true
                            error = null
                            status = null
                            scope.launch {
                                try {
                                    val path = repository.backup()
                                    status = if (path.isBlank()) "バックアップしました" else "バックアップしました: $path"
                                } catch (e: Exception) {
                                    error = e.message ?: "バックアップに失敗しました"
                                } finally {
                                    backingUp = false
                                }
                            }
                        },
                        enabled = !backingUp,
                        icon = Icons.Outlined.Backup,
                    )
                }
            }

            ElawsCard {
                Column {
                    Text("このアプリについて", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LabelValue("バージョン", BuildConfig.VERSION_NAME)
                    Spacer(Modifier.height(8.dp))
                    LabelValue("API", "/api/v1")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "elaws-viewer は個人用の法令ビューアです。Web と同じ配色・余白・文字組みを使っています。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun MergeRow(label: String, created: Int, updated: Int, skipped: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = ElawsMuted,
            modifier = Modifier.width(96.dp),
        )
        Text(
            "新規 $created / 更新 $updated / スキップ $skipped",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun LabelValue(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = ElawsMuted,
            modifier = Modifier.width(96.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun writeText(context: Context, uri: android.net.Uri, text: String) {
    context.contentResolver.openOutputStream(uri)?.use { stream ->
        stream.write(text.toByteArray(Charsets.UTF_8))
    } ?: throw IllegalStateException("書き込み先を開けませんでした")
}

private fun readText(context: Context, uri: android.net.Uri): String? =
    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
