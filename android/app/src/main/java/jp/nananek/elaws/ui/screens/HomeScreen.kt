package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    repository: ElawsRepository,
    onNavigate: (String) -> Unit,
    onAddLaw: () -> Unit,
    onOpenLaw: (lawId: String, anchor: String?) -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()

    TopLevelScaffold(
        currentRoute = "home",
        title = "法令一覧",
        onNavigate = onNavigate,
        actions = {
            IconButton(onClick = vm::refresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "更新")
            }
            IconButton(onClick = onAddLaw) {
                Icon(Icons.Outlined.Add, contentDescription = "法令を追加")
            }
        },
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
                    onValueChange = vm::setQuery,
                    label = "法令名で絞り込み",
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                    },
                )
            }

            if (state.loading) {
                item { LoadingState() }
            }

            if (state.error != null) {
                item { ErrorBanner(state.error!!, onRetry = vm::refresh) }
            }

            if (!state.loading && state.error == null && state.laws.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.MenuBook,
                        title = "まだ法令がありません",
                        message = "e-Gov を検索して、最初の法令を追加してください。",
                        actionLabel = "法令を追加",
                        onAction = onAddLaw,
                    )
                }
            }

            if (!state.loading && state.laws.isNotEmpty()) {
                item {
                    Text(
                        "${state.filtered.size} 件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(state.filtered, key = { it.uuid }) { law ->
                    LawRow(law = law, onClick = { onOpenLaw(law.filename, null) })
                }
            }
        }
    }
}

@Composable
private fun LawRow(law: DownloadedLaw, onClick: () -> Unit) {
    ElawsCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    law.lawTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    law.lawNum,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = ElawsAccent,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
