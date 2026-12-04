package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.Folder
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.HomeViewModel
import jp.nananek.elaws.util.HomeFolderNode
import jp.nananek.elaws.util.HomeTreeRow
import jp.nananek.elaws.util.buildHomeTree
import jp.nananek.elaws.util.flattenHomeTree

@Composable
fun HomeScreen(
    repository: ElawsRepository,
    onNavigate: (String) -> Unit,
    onAddLaw: () -> Unit,
    onOpenLaw: (lawId: String, anchor: String?) -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(repository))
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var knownPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var createParentUuid by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Folder?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var moveLawTarget by remember { mutableStateOf<DownloadedLaw?>(null) }
    var deleteLawTarget by remember { mutableStateOf<DownloadedLaw?>(null) }

    val tree = remember(state.laws, state.folders) {
        buildHomeTree(state.folders, state.laws)
    }

    LaunchedEffect(tree) {
        val all = mutableSetOf<String>()
        fun collect(node: HomeFolderNode) {
            all += node.path
            node.children.forEach(::collect)
        }
        collect(tree)
        // 初回と新規フォルダだけ自動展開し、利用者が折りたたんだ状態は保つ。
        expanded = expanded + (all - knownPaths)
        knownPaths = knownPaths + all
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.consumeMessage()
        }
    }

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
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val query = state.query.trim()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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

            if (!state.loading && query.isNotEmpty()) {
                item {
                    Text(
                        "${state.filtered.size} 件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
                items(state.filtered, key = { it.uuid }) { law ->
                    LawRow(
                        law = law,
                        modifier = Modifier.padding(start = 4.dp),
                        onClick = { onOpenLaw(law.filename, null) },
                        onMove = { moveLawTarget = law },
                        onDelete = { deleteLawTarget = law },
                    )
                }
                if (state.filtered.isEmpty()) {
                    item {
                        Text(
                            "一致する法令がありません",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElawsMuted,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else if (!state.loading && state.laws.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "${state.laws.size} 件の法令",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElawsMuted,
                        )
                        Text(
                            "${state.folders.size} 個のフォルダ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElawsMuted,
                        )
                    }
                }
                val rows = flattenHomeTree(tree, expanded)
                items(rows, key = { rowKey(it) }) { row ->
                    when (row) {
                        is HomeTreeRow.FolderRow -> FolderRow(
                            row = row,
                            onToggle = {
                                expanded = if (row.node.path in expanded) {
                                    expanded - row.node.path
                                } else {
                                    expanded + row.node.path
                                }
                            },
                            onAddChild = {
                                createParentUuid = row.node.folder?.uuid
                                showCreate = true
                            },
                            onRename = { renameTarget = row.node.folder },
                            onDelete = { deleteFolderTarget = row.node.folder },
                        )
                        is HomeTreeRow.LawRow -> LawRow(
                            law = row.law,
                            modifier = Modifier.padding(start = (row.depth * 20).dp),
                            onClick = { onOpenLaw(row.law.filename, null) },
                            onMove = { moveLawTarget = row.law },
                            onDelete = { deleteLawTarget = row.law },
                        )
                    }
                }
            }
        }
    }

    if (showCreate) {
        FolderNameDialog(
            title = "フォルダを作成",
            initial = "新規フォルダ",
            confirmLabel = "作成",
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                vm.createFolder(name, createParentUuid)
                showCreate = false
            },
        )
    }

    renameTarget?.let { folder ->
        FolderNameDialog(
            title = "フォルダ名を変更",
            initial = folder.title,
            confirmLabel = "保存",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                vm.renameFolder(folder.uuid, name)
                renameTarget = null
            },
        )
    }

    deleteFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text("フォルダを削除") },
            text = { Text("「${folder.title}」を削除します。中の法令は削除されません。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteFolder(folder.uuid)
                        deleteFolderTarget = null
                    },
                ) { Text("削除", color = ElawsDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text("取消") }
            },
        )
    }

    moveLawTarget?.let { law ->
        MoveLawDialog(
            law = law,
            folders = state.folders,
            onDismiss = { moveLawTarget = null },
            onSelect = { path ->
                vm.moveLaw(law.filename, path)
                moveLawTarget = null
            },
        )
    }

    deleteLawTarget?.let { law ->
        AlertDialog(
            onDismissRequest = { deleteLawTarget = null },
            title = { Text("法令を削除") },
            text = { Text("「${law.lawTitle}」を一覧から削除します。ハイライトやブックマークは保持されます。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteLaw(law.filename)
                        deleteLawTarget = null
                    },
                ) { Text("削除", color = ElawsDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteLawTarget = null }) { Text("取消") }
            },
        )
    }
}

private fun rowKey(row: HomeTreeRow): String = when (row) {
    is HomeTreeRow.FolderRow -> "folder:${row.node.path}"
    is HomeTreeRow.LawRow -> "law:${row.law.uuid}"
}

@Composable
private fun FolderRow(
    row: HomeTreeRow.FolderRow,
    onToggle: () -> Unit,
    onAddChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val node = row.node
    val isRoot = node.folder == null
    val isSynthetic = node.synthetic
    val label = when {
        isSynthetic -> node.folder?.title ?: "未分類"
        isRoot -> "ルート"
        else -> node.folder?.title ?: ""
    }
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = row.hasChildren, onClick = onToggle)
            .padding(
                start = (node.depth * 20 + 4).dp,
                end = 4.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (row.expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
            contentDescription = if (row.expanded) "折りたたむ" else "展開する",
            tint = if (row.hasChildren) ElawsMuted else ElawsMuted.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            if (row.expanded) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
            contentDescription = null,
            tint = ElawsAccent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (node.laws.isNotEmpty()) {
            Text(
                "${node.laws.size}",
                style = MaterialTheme.typography.labelMedium,
                color = ElawsMuted,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "フォルダ操作",
                    tint = ElawsMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!isSynthetic) {
                    DropdownMenuItem(
                        text = { Text("子フォルダを追加") },
                        leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                        onClick = { menuOpen = false; onAddChild() },
                    )
                }
                if (!isRoot && !isSynthetic) {
                    DropdownMenuItem(
                        text = { Text("名前変更") },
                        onClick = { menuOpen = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text("削除", color = ElawsDanger) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun LawRow(
    law: DownloadedLaw,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    ElawsCard(onClick = onClick, modifier = modifier) {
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
            Spacer(Modifier.width(4.dp))
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "法令操作",
                        tint = ElawsMuted,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("フォルダへ移動") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                        onClick = { menuOpen = false; onMove() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("削除", color = ElawsDanger) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("フォルダ名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(draft.trim()) },
                enabled = draft.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun MoveLawDialog(
    law: DownloadedLaw,
    folders: List<Folder>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val options = remember(folders) {
        val list = mutableListOf<Pair<Folder?, Int>>()
        list += null to 0
        folders
            .sortedBy { it.path }
            .forEach { folder ->
                val depth = folder.path.trim('/').count { it == '/' }.coerceAtLeast(0)
                list += folder to depth
            }
        list
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("フォルダへ移動") },
        text = {
            Column {
                Text(
                    law.lawTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(options, key = { it.first?.uuid ?: "__root__" }) { (folder, depth) ->
                        val current = (law.filepath.ifBlank { "/" })
                        val target = folder?.path ?: "/"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(target) }
                                .padding(
                                    start = (depth * 16 + 8).dp,
                                    end = 8.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = if (current == target) ElawsAccent else ElawsMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                folder?.title ?: "ルート",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (current == target) ElawsAccent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (current == target) {
                                Text(
                                    "現在",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElawsAccent,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        },
    )
}
