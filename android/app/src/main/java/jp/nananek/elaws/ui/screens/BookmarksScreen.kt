package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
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
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.BookmarkGroup
import jp.nananek.elaws.ui.viewmodel.BookmarksViewModel

@Composable
fun BookmarksScreen(
    repository: ElawsRepository,
    onNavigate: (String) -> Unit,
    onOpenLaw: (lawId: String, anchor: String?) -> Unit,
    onOpenSearch: (() -> Unit)? = null,
    onOpenTabs: (() -> Unit)? = null,
) {
    val vm: BookmarksViewModel = viewModel(factory = BookmarksViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()

    TopLevelScaffold(
        currentRoute = "bookmarks",
        title = "ブックマーク",
        onNavigate = onNavigate,
        onOpenSearch = onOpenSearch,
        onOpenTabs = onOpenTabs,
        actions = {
            IconButton(onClick = vm::refresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "更新")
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
            if (state.loading) item { LoadingState() }
            if (state.error != null) item { ErrorBanner(state.error!!, onRetry = vm::refresh) }
            if (!state.loading && state.error == null && state.groups.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.BookmarkBorder,
                        title = "まだブックマークがありません",
                        message = "法令本文の長押しメニューから追加できます。",
                    )
                }
            }
            items(state.groups, key = { it.lawNo }) { group ->
                BookmarkGroupSection(
                    group = group,
                    onOpen = { anchor -> group.lawId?.let { onOpenLaw(it, anchor) } },
                    onDelete = vm::delete,
                )
            }
        }
    }
}

@Composable
private fun BookmarkGroupSection(
    group: BookmarkGroup,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Column {
        Text(
            group.lawTitle,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            group.bookmarks.forEach { bookmark ->
                ElawsCard(onClick = { onOpen(bookmark.anchor) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                bookmark.title,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                bookmark.anchor,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ElawsMuted,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { onDelete(bookmark.uuid) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "ブックマークを削除",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
