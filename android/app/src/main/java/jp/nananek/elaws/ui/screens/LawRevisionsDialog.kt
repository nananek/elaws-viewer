package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.nananek.elaws.data.EgovLawItem
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.ui.components.RevisionBadge
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.ui.viewmodel.RoppoViewModel
import jp.nananek.elaws.util.computeRevisionStatus
import jp.nananek.elaws.util.revisionStatusFromEgov
import kotlinx.coroutines.launch

/**
 * 改正履歴と版管理。e-Gov の全リビジョンを表示し、取得済みの版を開いたり、
 * 過去版・未施行版をダウンロードして開いたりできる。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LawRevisionsDialog(
    repository: ElawsRepository,
    roppoViewModel: RoppoViewModel,
    lawId: String,
    lawTitle: String,
    lawNum: String,
    currentRevisionId: String? = lawId,
    pinnedRevisionId: String? = null,
    autoLatest: Boolean = false,
    canSetAutoLatest: Boolean = false,
    onAutoLatest: (() -> Unit)? = null,
    onSelectRevision: ((String) -> Unit)? = null,
    onOpenLaw: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by roppoViewModel.state.collectAsStateWithLifecycle()
    val baseId = lawId.substringBefore('_')
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var revisions by remember { mutableStateOf<List<EgovLawItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyRevision by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(baseId) {
        loading = true
        error = null
        try {
            revisions = repository.lawRevisions(baseId)
                .sortedByDescending { it.revision_info.amendment_enforcement_date.orEmpty() }
        } catch (e: Exception) {
            error = e.message ?: "改正履歴を取得できませんでした"
        } finally {
            loading = false
        }
    }

    fun downloadAndOpen(revisionId: String) {
        if (busyRevision != null) return
        scope.launch {
            busyRevision = revisionId
            error = null
            try {
                val response = repository.downloadLaw(baseId, revisionId)
                roppoViewModel.refresh()
                onSelectRevision?.invoke(revisionId)
                onOpenLaw(response.lawId)
            } catch (e: Exception) {
                error = e.message ?: "版を取得できませんでした"
            } finally {
                busyRevision = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ElawsBg,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "改正履歴",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (lawNum.isBlank()) lawTitle else "$lawTitle · $lawNum",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElawsMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "閉じる")
                }
            }

            if (error != null) {
                Text(
                    error!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsDanger,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            if (canSetAutoLatest || autoLatest) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "自動最新",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ElawsInk,
                            )
                            if (autoLatest) {
                                Text(
                                    "設定中",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElawsAccent,
                                    modifier = Modifier
                                        .background(ElawsAccentSoft, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            "e-Gov の現行版を開きます",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElawsMuted,
                        )
                    }
                    TextButton(
                        onClick = {
                            onAutoLatest?.invoke()
                            onDismiss()
                        },
                        enabled = onAutoLatest != null,
                    ) {
                        Text(
                            if (autoLatest) "現行版を開く" else "この設定にする",
                            color = ElawsAccent,
                        )
                    }
                }
                HorizontalDivider()
            }

            when {
                loading -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.dp,
                        color = ElawsAccent,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text("改正履歴を読み込み中…", color = ElawsMuted)
                }
                revisions.isEmpty() -> Text(
                    "改正履歴がありません。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                )
                else -> {
                    val allIds = revisions.map { it.revision_info.law_revision_id }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 12.dp,
                            vertical = 8.dp,
                        ),
                    ) {
                        items(revisions, key = { it.revision_info.law_revision_id }) { revision ->
                            val revisionId = revision.revision_info.law_revision_id
                            val status = revisionStatusFromEgov(
                                revision.revision_info.current_revision_status,
                            ) ?: computeRevisionStatus(revisionId, allIds)
                            val downloaded = state.laws.firstOrNull { it.filename == revisionId }
                            val isOpen = revisionId == currentRevisionId
                            val isPinned = revisionId == pinnedRevisionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            revision.revision_info.amendment_enforcement_date
                                                ?: "施行日不明",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ElawsInk,
                                        )
                                        RevisionBadge(status)
                                        if (isOpen) {
                                            Badge("表示中", ElawsAccentSoft, ElawsAccent)
                                        }
                                        if (isPinned && !autoLatest) {
                                            Badge("設定中", ElawsAccentSoft, ElawsAccent)
                                        }
                                        if (downloaded != null && !isOpen && !isPinned) {
                                            Badge("取得済み", ElawsSurfaceMuted, ElawsMuted)
                                        }
                                    }
                                    Text(
                                        revisionId,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = ElawsMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    onClick = {
                                        if (downloaded != null) {
                                            onSelectRevision?.invoke(revisionId)
                                            onOpenLaw(downloaded.filename)
                                        } else {
                                            downloadAndOpen(revisionId)
                                        }
                                    },
                                    enabled = busyRevision == null && !isOpen,
                                ) {
                                    Text(
                                        when {
                                            isOpen -> "表示中"
                                            busyRevision == revisionId -> "取得中…"
                                            downloaded != null -> "開く"
                                            else -> "取得して開く"
                                        },
                                        color = ElawsAccent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(label: String, background: androidx.compose.ui.graphics.Color, color: androidx.compose.ui.graphics.Color) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .background(background, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
