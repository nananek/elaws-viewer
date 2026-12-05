package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.TagEntity
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.components.showBrief
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.tagColor
import jp.nananek.elaws.ui.viewmodel.TagsViewModel
import kotlinx.coroutines.launch

@Composable
fun TagsScreen(
    repository: ElawsRepository,
    onNavigate: (String) -> Unit,
    onOpenSearch: (() -> Unit)? = null,
    onOpenTabs: (() -> Unit)? = null,
) {
    val vm: TagsViewModel = viewModel(factory = TagsViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var renameTarget by remember { mutableStateOf<TagEntity?>(null) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        vm.consumeMessage()
        scope.launch { snackbar.showBrief(message) }
    }

    TopLevelScaffold(
        currentRoute = "tags",
        title = "タグ",
        onNavigate = onNavigate,
        onOpenSearch = onOpenSearch,
        onOpenTabs = onOpenTabs,
        actions = {
            IconButton(onClick = vm::refresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "更新")
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "条文の位置に付ける分類です。8 つ固定で名前を変更できます。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                )
            }
            if (state.loading) item { LoadingState() }
            if (state.error != null) item { ErrorBanner(state.error!!, onRetry = vm::refresh) }
            if (!state.loading && state.error == null && state.entities.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Label,
                        title = "タグがありません",
                        message = "サーバーにタグ定義が見つかりませんでした。",
                    )
                }
            }
            items(state.entities, key = { it.tagNumber }) { entity ->
                TagRow(entity = entity, onRename = { renameTarget = entity })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    renameTarget?.let { entity ->
        var draft by remember(entity.tagNumber) { mutableStateOf(entity.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("タグ名を変更") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("タグ名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.rename(entity.tagNumber, draft)
                        renameTarget = null
                    },
                    enabled = draft.isNotBlank(),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun TagRow(entity: TagEntity, onRename: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(tagColor(entity.colorType), MaterialTheme.shapes.small),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            "#${entity.tagNumber}",
            style = MaterialTheme.typography.bodyMedium,
            color = ElawsMuted,
            modifier = Modifier.width(40.dp),
        )
        Text(
            entity.title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRename) { Text("名前変更") }
    }
}
