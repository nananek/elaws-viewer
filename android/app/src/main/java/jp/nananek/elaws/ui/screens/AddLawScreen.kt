package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.EgovLawItem
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.ElawsTopAppBar
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.components.PrimaryButton
import jp.nananek.elaws.ui.components.RevisionBadge
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.AddLawViewModel
import jp.nananek.elaws.util.computeRevisionStatus
import jp.nananek.elaws.util.revisionStatusFromEgov

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLawScreen(
    repository: ElawsRepository,
    onBack: () -> Unit,
    onDownloaded: (lawId: String, auto: Boolean) -> Unit,
) {
    val vm: AddLawViewModel = viewModel(factory = AddLawViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.downloadedLawId) {
        val id = state.downloadedLawId
        if (id != null) {
            val auto = state.downloadedAutoLatest
            vm.clearDownloaded()
            onDownloaded(id, auto)
        }
    }

    Scaffold(
        containerColor = ElawsBg,
        topBar = { ElawsTopAppBar("法令を追加", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ElawsTextField(
                    value = state.query,
                    onValueChange = vm::onQueryChange,
                    label = "法令名 (2文字以上)",
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                    },
                )
            }

            if (state.loading) item { LoadingState() }
            if (state.error != null) item { ErrorBanner(state.error!!) }

            if (!state.loading && state.query.trim().length >= 2 && state.results.isEmpty() && state.error == null) {
                item {
                    Text(
                        "一致する法令がありません",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ElawsMuted,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }

            items(state.results, key = { it.revision_info.law_revision_id }) { item ->
                ResultRow(
                    item = item,
                    downloading = state.downloading,
                    onDownloadCurrent = { vm.download(item, autoLatest = true) },
                    onOtherRevisions = { vm.showRevisions(item) },
                )
            }
        }
    }

    val revisionsFor = state.revisionsFor
    if (revisionsFor != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = vm::hideRevisions,
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "改正履歴",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "選んだ版に固定して追加します。自動最新は検索結果の「自動最新で追加」を使います。",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 0.dp),
                )
                Text(
                    revisionsFor.revision_info.law_title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = ElawsMuted,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(8.dp))
                when {
                    state.loadingRevisions -> LoadingState()
                    state.revisions.isEmpty() -> Text(
                        "改正版が見つかりません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                    else -> {
                        val allIds = state.revisions.map { it.revision_info.law_revision_id }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                            items(state.revisions, key = { it.revision_info.law_revision_id }) { revision ->
                                val revisionId = revision.revision_info.law_revision_id
                                val status = revisionStatusFromEgov(
                                    revision.revision_info.current_revision_status,
                                ) ?: computeRevisionStatus(revisionId, allIds)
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
                                                revision.revision_info.amendment_enforcement_date
                                                    ?: "施行日不明",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                            )
                                            RevisionBadge(status)
                                        }
                                        Text(
                                            revisionId,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = ElawsMuted,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    TextButton(
                                        onClick = {
                                            vm.download(revisionsFor, revisionId, autoLatest = false)
                                        },
                                        enabled = !state.downloading,
                                    ) { Text("この版で固定して追加") }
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
private fun ResultRow(
    item: EgovLawItem,
    downloading: Boolean,
    onDownloadCurrent: () -> Unit,
    onOtherRevisions: () -> Unit,
) {
    ElawsCard {
        Column(Modifier.fillMaxWidth()) {
            Text(
                item.revision_info.law_title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                item.law_info.law_num,
                style = MaterialTheme.typography.bodyMedium,
                color = ElawsMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.revision_info.amendment_enforcement_date?.let {
                Spacer(Modifier.height(2.dp))
                Text("$it 施行", style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOtherRevisions, enabled = !downloading) {
                    Text("改正履歴を見る")
                }
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    text = if (downloading) "取得中…" else "自動最新で追加",
                    onClick = onDownloadCurrent,
                    enabled = !downloading,
                    modifier = Modifier.width(180.dp),
                )
            }
        }
    }
}
