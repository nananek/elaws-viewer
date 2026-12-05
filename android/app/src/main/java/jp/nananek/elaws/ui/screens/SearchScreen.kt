package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.SearchHit
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
    repository: ElawsRepository,
    onNavigate: (String) -> Unit,
    onOpenLaw: (lawId: String, anchor: String?) -> Unit,
    onOpenSearch: (() -> Unit)? = null,
    onOpenTabs: (() -> Unit)? = null,
) {
    val vm: SearchViewModel = viewModel(factory = SearchViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()

    TopLevelScaffold(
        currentRoute = "search",
        title = "横断検索",
        onNavigate = onNavigate,
        onOpenSearch = onOpenSearch,
        onOpenTabs = onOpenTabs,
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
                    label = "キーワード (2文字以上)",
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                    },
                )
            }

            if (state.loading) item { LoadingState() }
            if (state.error != null) item { ErrorBanner(state.error!!) }

            if (!state.loading && state.query.trim().length >= 2 && state.hits.isEmpty() && state.error == null) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = "一致する条文がありません",
                        message = "別のキーワードで検索してください。",
                    )
                }
            }

            if (state.hits.isNotEmpty()) {
                item {
                    Text(
                        "${state.hits.size} 件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                }
                items(state.hits, key = { "${it.lawId}-${it.anchor}-${it.row}" }) { hit ->
                    SearchHitRow(hit = hit, onClick = { onOpenLaw(hit.lawId, hit.anchor) })
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(hit: SearchHit, onClick: () -> Unit) {
    ElawsCard(onClick = onClick) {
        Column {
            Text(
                hit.lawTitle,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                hit.anchor,
                style = MaterialTheme.typography.bodyMedium,
                color = ElawsMuted,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                HtmlCompat.fromHtml(hit.snippet, HtmlCompat.FROM_HTML_MODE_COMPACT).toString(),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
