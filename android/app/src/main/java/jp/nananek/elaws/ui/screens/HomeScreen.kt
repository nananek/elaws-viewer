package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.Folder
import jp.nananek.elaws.data.RecentLawStore
import jp.nananek.elaws.data.RoppoGroup
import jp.nananek.elaws.data.RoppoGroupInput
import jp.nananek.elaws.data.RoppoItem
import jp.nananek.elaws.data.RoppoItemInput
import jp.nananek.elaws.data.RoppoSet
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.AutoLatestBadge
import jp.nananek.elaws.ui.components.PrimaryButton
import jp.nananek.elaws.ui.components.RevisionBadge
import jp.nananek.elaws.ui.components.SecondaryButton
import jp.nananek.elaws.ui.components.showBrief
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.util.HomeFolderNode
import jp.nananek.elaws.util.RevisionStatus
import jp.nananek.elaws.util.computeRevisionStatus
import jp.nananek.elaws.util.buildHomeTree
import jp.nananek.elaws.util.findDownloadedLaw
import jp.nananek.elaws.util.findLatestDownloadedLaw
import jp.nananek.elaws.util.findHomeNode
import jp.nananek.elaws.util.UNCATEGORIZED_FOLDER
import jp.nananek.elaws.util.homeAncestors
import jp.nananek.elaws.util.normalizeLawTitle
import jp.nananek.elaws.ui.viewmodel.RoppoViewModel
import kotlinx.coroutines.launch

private sealed interface Browse {
    val kind: String
    val setId: String? get() = null
    val groupId: String? get() = null
    val folderUuid: String? get() = null

    data class Library(override val folderUuid: String? = null) : Browse {
        override val kind = "library"
    }

    data class SetRoot(override val setId: String) : Browse {
        override val kind = "set-root"
    }

    data class SetGroup(override val setId: String, override val groupId: String) : Browse {
        override val kind = "set-group"
    }
}

private data class SetRevisionTarget(
    val set: RoppoSet,
    val item: RoppoItem,
    val baseLawId: String,
    val lawNum: String,
)

private val BrowseSaver = listSaver<Browse, String>(
    save = { listOf(it.kind, it.setId.orEmpty(), it.groupId.orEmpty(), it.folderUuid.orEmpty()) },
    restore = { values ->
        when (values.getOrNull(0)) {
            "set-root" -> Browse.SetRoot(values.getOrElse(1) { "" })
            "set-group" -> Browse.SetGroup(
                values.getOrElse(1) { "" },
                values.getOrElse(2) { "" },
            )
            else -> Browse.Library(values.getOrElse(3) { "" }.ifBlank { null })
        }
    },
)

@OptIn(ExperimentalLayoutApi::class)
private fun revisionStatus(law: DownloadedLaw?, laws: List<DownloadedLaw>): RevisionStatus? {
    if (law == null) return null
    val siblings = laws.filter { it.lawNum == law.lawNum }.map { it.filename }
    return computeRevisionStatus(law.filename, siblings)
}

@Composable
fun HomeScreen(
    repository: ElawsRepository,
    roppoViewModel: RoppoViewModel,
    recentLaw: RecentLawStore.RecentLaw?,
    onOpenRecent: () -> Unit,
    onClearRecent: () -> Unit,
    onNavigate: (String) -> Unit,
    onAddLaw: () -> Unit,
    onOpenLaw: (lawId: String, anchor: String?, auto: Boolean) -> Unit,
    onOpenTabs: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val state by roppoViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var browse by rememberSaveable(stateSaver = BrowseSaver) {
        mutableStateOf<Browse>(Browse.Library())
    }
    var query by rememberSaveable { mutableStateOf("") }
    var grid by rememberSaveable { mutableStateOf(false) }
    var expandedSets by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCreateFolder by rememberSaveable { mutableStateOf(false) }
    var createParentUuid by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Folder?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var moveLawTarget by remember { mutableStateOf<DownloadedLaw?>(null) }
    var deleteLawTarget by remember { mutableStateOf<DownloadedLaw?>(null) }
    var showCreateSet by rememberSaveable { mutableStateOf(false) }
    var editingSet by remember { mutableStateOf<RoppoSet?>(null) }
    var revisionTarget by remember { mutableStateOf<SetRevisionTarget?>(null) }

    val tree = remember(state.folders, state.laws) {
        buildHomeTree(state.folders, state.laws)
    }
    val currentPath = when (val current = browse) {
        is Browse.Library -> current.folderUuid?.let { uuid ->
            state.folders.firstOrNull { it.uuid == uuid }?.path
                ?: if (uuid == UNCATEGORIZED_FOLDER) UNCATEGORIZED_FOLDER else null
        } ?: "/"
        else -> null
    }
    val currentNode = remember(tree, currentPath) {
        currentPath?.let { findHomeNode(tree, it) } ?: tree
    }
    val currentSet = when (val current = browse) {
        is Browse.SetRoot -> state.sets.firstOrNull { it.uuid == current.setId }
        is Browse.SetGroup -> state.sets.firstOrNull { it.uuid == current.setId }
        else -> null
    }
    val currentGroup = when (val current = browse) {
        is Browse.SetGroup -> currentSet?.groups?.firstOrNull { it.uuid == current.groupId }
        else -> null
    }

    LaunchedEffect(state.loading, currentSet) {
        if (!state.loading && browse is Browse.SetRoot && currentSet == null) {
            browse = Browse.Library()
        }
        if (!state.loading && browse is Browse.SetGroup) {
            if (currentSet == null) {
                browse = Browse.Library()
            } else if (currentGroup == null) {
                browse = Browse.SetRoot(currentSet.uuid)
            }
        }
    }

    // Reopen the set chosen last time. Selecting another set in the tab sheet
    // also moves the browser to that set.
    val browseSetId = when (val current = browse) {
        is Browse.Library -> RoppoViewModel.MY_SELECT_ID
        is Browse.SetRoot -> current.setId
        is Browse.SetGroup -> current.setId
    }
    LaunchedEffect(state.loading, state.selectedId, browseSetId) {
        if (state.loading || state.selectedId.isEmpty() || state.selectedId == browseSetId) {
            return@LaunchedEffect
        }
        val selected = state.sets.firstOrNull { it.uuid == state.selectedId }
            ?: return@LaunchedEffect
        browse = if (selected.uuid == RoppoViewModel.MY_SELECT_ID) {
            Browse.Library()
        } else {
            Browse.SetRoot(selected.uuid)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        roppoViewModel.consumeMessage()
        scope.launch { snackbar.showBrief(message) }
    }

    val mySelect = state.sets.firstOrNull { it.uuid == RoppoViewModel.MY_SELECT_ID }

    fun openLibrary(folderUuid: String?) {
        roppoViewModel.selectSet(RoppoViewModel.MY_SELECT_ID)
        browse = Browse.Library(folderUuid)
        query = ""
        scope.launch { drawerState.close() }
    }

    fun openSet(set: RoppoSet) {
        roppoViewModel.selectSet(set.uuid)
        expandedSets = expandedSets + set.uuid
        browse = if (set.uuid == RoppoViewModel.MY_SELECT_ID) {
            Browse.Library()
        } else {
            Browse.SetRoot(set.uuid)
        }
        query = ""
        scope.launch { drawerState.close() }
    }

    fun openGroup(set: RoppoSet, group: RoppoGroup) {
        roppoViewModel.selectSet(set.uuid)
        browse = if (set.uuid == RoppoViewModel.MY_SELECT_ID) {
            Browse.Library(group.uuid)
        } else {
            Browse.SetGroup(set.uuid, group.uuid)
        }
        query = ""
        scope.launch { drawerState.close() }
    }

    fun showRevisions(item: RoppoItem) {
        val set = currentSet ?: return
        val known = item.lawId
            ?: findLatestDownloadedLaw(state.laws, item.lawTitle)?.filename
        val lawNum = state.laws.firstOrNull { it.filename == known }?.lawNum.orEmpty()
        val base = known?.substringBefore('_')
        if (!base.isNullOrBlank()) {
            revisionTarget = SetRevisionTarget(set, item, base, lawNum)
            return
        }
        roppoViewModel.resolveRevisionLawId(item.lawTitle, item.lawId) { baseId ->
            if (baseId != null) {
                revisionTarget = SetRevisionTarget(set, item, baseId, "")
            }
        }
    }

    fun setRevisionItem(target: SetRevisionTarget, lawId: String?, autoLatest: Boolean) {
        if (target.set.readOnly || target.set.uuid == RoppoViewModel.MY_SELECT_ID) return
        val groups = target.set.groups.map { group ->
            RoppoGroupInput(
                title = group.title,
                items = group.items.map { item ->
                    if (item.uuid == target.item.uuid) {
                        RoppoItemInput(
                            lawTitle = item.lawTitle,
                            lawId = lawId,
                            autoLatest = autoLatest,
                        )
                    } else {
                        RoppoItemInput(
                            lawTitle = item.lawTitle,
                            lawId = if (item.autoLatest) null else item.lawId,
                            autoLatest = item.autoLatest,
                        )
                    }
                },
            )
        }
        roppoViewModel.saveSet(target.set.uuid, target.set.name, groups)
    }

    fun applyAutoLatest(target: SetRevisionTarget) {
        setRevisionItem(target, null, true)
        roppoViewModel.openItem(target.item.lawTitle, null, latest = true) { lawId, auto ->
            onOpenLaw(lawId, null, auto)
        }
        revisionTarget = null
    }

    fun applyRevision(target: SetRevisionTarget, revisionId: String) {
        setRevisionItem(target, revisionId, false)
    }

    val title = when (val current = browse) {
        is Browse.SetRoot -> currentSet?.name ?: "法令一覧"
        is Browse.SetGroup -> currentGroup?.title ?: currentSet?.name ?: "法令一覧"
        is Browse.Library -> currentNode.folder?.title ?: mySelect?.name ?: "法令一覧"
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(304.dp)) {
                SetDrawer(
                    sets = state.sets,
                    browse = browse,
                    expandedSets = expandedSets,
                    onToggleSet = { uuid ->
                        expandedSets = if (uuid in expandedSets) expandedSets - uuid else expandedSets + uuid
                    },
                    onOpenSet = ::openSet,
                    onOpenGroup = ::openGroup,
                    onCreateSet = { showCreateSet = true },
                )
            }
        },
    ) {
        TopLevelScaffold(
            currentRoute = "home",
            title = title,
            onNavigate = onNavigate,
            onMenu = { scope.launch { drawerState.open() } },
            onOpenSearch = onOpenSearch,
            onOpenTabs = onOpenTabs,
            actions = {
                IconButton(onClick = { grid = !grid }) {
                    Icon(
                        if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = if (grid) "リスト表示" else "グリッド表示",
                    )
                }
                IconButton(onClick = roppoViewModel::refresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "更新")
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (recentLaw != null && browse is Browse.Library) {
                    RecentLawCard(
                        law = recentLaw,
                        onOpen = onOpenRecent,
                        onClear = onClearRecent,
                    )
                }
                BreadcrumbRow(
                    browse = browse,
                    set = currentSet,
                    group = currentGroup,
                    tree = tree,
                    currentPath = currentPath,
                    onOpenLibrary = ::openLibrary,
                    onOpenSet = { set -> openSet(set) },
                )
                Text(
                    when {
                        browse is Browse.Library ->
                            "${state.laws.size} 件の法令 · ${state.folders.size} 個のフォルダ"
                        currentSet != null ->
                            "${currentSet.groups.sumOf { it.items.size }} 法令" +
                                if (currentSet.readOnly) " · 公式セット（読み取り専用）" else ""
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                HomeActions(
                    browse = browse,
                    set = currentSet,
                    preparing = state.preparing,
                    onNewFolder = {
                        createParentUuid = currentNode.folder?.uuid
                        showCreateFolder = true
                    },
                    onAddLaw = onAddLaw,
                    onEditSet = { set -> editingSet = set },
                    onPrepareSet = { set -> roppoViewModel.prepareSet(set) },
                )
                ElawsTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = if (browse is Browse.Library) "このフォルダ内を検索" else "このセット内の法令名を検索",
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Box(Modifier.weight(1f)) {
                    when (val current = browse) {
                        is Browse.Library -> LibraryContent(
                            node = currentNode,
                            allLaws = state.laws,
                            query = query,
                            grid = grid,
                            libraryIsEmpty = state.laws.isEmpty() && state.folders.isEmpty(),
                            onOpenFolder = ::openLibrary,
                            onAddChild = { folder ->
                                createParentUuid = folder?.uuid
                                showCreateFolder = true
                            },
                            onRenameFolder = { renameTarget = it },
                            onDeleteFolder = { deleteFolderTarget = it },
                            onOpenLaw = { law ->
                                roppoViewModel.openItem(
                                    law.lawTitle,
                                    law.filename,
                                    latest = law.autoLatest,
                                ) { lawId, auto ->
                                    onOpenLaw(lawId, null, auto)
                                }
                            },
                            onMoveLaw = { moveLawTarget = it },
                            onDeleteLaw = { deleteLawTarget = it },
                            onAddLaw = onAddLaw,
                        )
                        is Browse.SetRoot -> SetGroupsContent(
                            set = currentSet ?: return@Box,
                            laws = state.laws,
                            query = query,
                            onOpenGroup = { group -> currentSet?.let { openGroup(it, group) } },
                        )
                        is Browse.SetGroup -> {
                            val set = currentSet ?: return@Box
                            SetGroupContent(
                                set = set,
                                items = currentGroup?.items.orEmpty(),
                                laws = state.laws,
                                query = query,
                                official = set.readOnly,
                                busyTitle = state.busyTitle,
                                onOpenItem = { item ->
                                    roppoViewModel.openItem(
                                        item.lawTitle,
                                        item.lawId,
                                        latest = set.readOnly || item.autoLatest,
                                    ) { lawId, auto ->
                                        onOpenLaw(lawId, null, auto)
                                    }
                                },
                                onShowRevisions = ::showRevisions,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        FolderNameDialog(
            title = "フォルダを作成",
            label = "フォルダ名",
            initial = "新規フォルダ",
            confirmLabel = "作成",
            onDismiss = { showCreateFolder = false },
            onConfirm = { name ->
                roppoViewModel.createFolder(name, createParentUuid)
                showCreateFolder = false
            },
        )
    }

    renameTarget?.let { folder ->
        FolderNameDialog(
            title = "フォルダ名を変更",
            label = "フォルダ名",
            initial = folder.title,
            confirmLabel = "保存",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                roppoViewModel.renameFolder(folder.uuid, name)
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
                TextButton(onClick = {
                    roppoViewModel.deleteFolder(folder.uuid)
                    if (browse is Browse.Library && browse.folderUuid == folder.uuid) {
                        browse = Browse.Library()
                    }
                    deleteFolderTarget = null
                }) { Text("削除", color = ElawsDanger) }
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
                roppoViewModel.moveLaw(law.filename, path)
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
                TextButton(onClick = {
                    roppoViewModel.deleteLaw(law.filename)
                    deleteLawTarget = null
                }) { Text("削除", color = ElawsDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteLawTarget = null }) { Text("取消") }
            },
        )
    }

    revisionTarget?.let { target ->
        val editable = !target.set.readOnly && target.set.uuid != RoppoViewModel.MY_SELECT_ID
        val autoLatest = target.set.readOnly || target.item.autoLatest
        LawRevisionsDialog(
            repository = repository,
            roppoViewModel = roppoViewModel,
            lawId = target.baseLawId,
            lawTitle = target.item.lawTitle,
            lawNum = target.lawNum,
            currentRevisionId = null,
            pinnedRevisionId = if (autoLatest) null else target.item.lawId,
            autoLatest = autoLatest,
            canSetAutoLatest = editable,
            onAutoLatest = { applyAutoLatest(target) },
            onSelectRevision = { revisionId -> applyRevision(target, revisionId) },
            onOpenLaw = { lawId ->
                revisionTarget = null
                onOpenLaw(lawId, null, false)
            },
            onDismiss = { revisionTarget = null },
        )
    }

    if (showCreateSet) {
        FolderNameDialog(
            title = "新しい六法セット",
            label = "セット名",
            initial = "新しい六法セット",
            confirmLabel = "作成",
            onDismiss = { showCreateSet = false },
            onConfirm = { name ->
                showCreateSet = false
                roppoViewModel.createSet(name) { set -> editingSet = set }
            },
        )
    }

    editingSet?.let { set ->
        RoppoSetEditorDialog(
            set = set,
            laws = state.laws,
            onDismiss = { editingSet = null },
            onSave = { name, groups ->
                roppoViewModel.saveSet(set.uuid, name, groups) { editingSet = null }
            },
            onDelete = {
                roppoViewModel.deleteSet(set.uuid) {
                    editingSet = null
                    browse = Browse.Library()
                }
            },
        )
    }
}

@Composable
private fun SetDrawer(
    sets: List<RoppoSet>,
    browse: Browse,
    expandedSets: Set<String>,
    onToggleSet: (String) -> Unit,
    onOpenSet: (RoppoSet) -> Unit,
    onOpenGroup: (RoppoSet, RoppoGroup) -> Unit,
    onCreateSet: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "六法セット",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElawsMuted,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCreateSet, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = "新しい六法セット", tint = ElawsMuted)
                }
            }
        }
        items(sets, key = { it.uuid }) { set ->
            val active = if (browse is Browse.Library) {
                set.uuid == RoppoViewModel.MY_SELECT_ID
            } else {
                browse.setId == set.uuid
            }
            val expanded = set.uuid in expandedSets || active
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (active) ElawsAccentSoft else ElawsSurface,
                            RoundedCornerShape(6.dp),
                        )
                        .clickable {
                            if (active && set.uuid != RoppoViewModel.MY_SELECT_ID) {
                                onToggleSet(set.uuid)
                            } else {
                                onOpenSet(set)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = ElawsAccent,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        set.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) ElawsAccent else ElawsInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (set.readOnly) {
                        Text(
                            "固定",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElawsMuted,
                            modifier = Modifier
                                .background(ElawsSurfaceMuted, RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                if (expanded) {
                    set.groups.forEach { group ->
                        val groupActive = if (browse is Browse.Library && set.uuid == RoppoViewModel.MY_SELECT_ID) {
                            browse.folderUuid == group.uuid
                        } else {
                            browse is Browse.SetGroup && browse.setId == set.uuid &&
                                browse.groupId == group.uuid
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp)
                                .background(
                                    if (groupActive) ElawsAccentSoft else ElawsSurface,
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable { onOpenGroup(set, group) }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = if (groupActive) ElawsAccent else ElawsMuted,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                group.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (groupActive) ElawsAccent else ElawsMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbRow(
    browse: Browse,
    set: RoppoSet?,
    group: RoppoGroup?,
    tree: HomeFolderNode,
    currentPath: String?,
    onOpenLibrary: (String?) -> Unit,
    onOpenSet: (RoppoSet) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (browse) {
            is Browse.Library -> {
                val ancestors = if (currentPath != null && currentPath != "/") {
                    homeAncestors(tree, currentPath).drop(1)
                } else {
                    emptyList()
                }
                Text(
                    RoppoViewModel.MY_SELECT_NAME,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ancestors.isEmpty()) ElawsInk else ElawsMuted,
                    fontWeight = if (ancestors.isEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clickable { onOpenLibrary(null) },
                )
                ancestors.forEach { node ->
                    Text(" / ", color = ElawsMuted, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        node.folder?.title ?: "未分類",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsInk,
                        modifier = Modifier.clickable { onOpenLibrary(node.folder?.uuid) },
                    )
                }
            }
            is Browse.SetRoot -> {
                Text(
                    set?.name ?: "六法セット",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsInk,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            is Browse.SetGroup -> {
                Text(
                    set?.name ?: "六法セット",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsMuted,
                    modifier = Modifier.clickable { set?.let(onOpenSet) },
                )
                Text(" / ", color = ElawsMuted, style = MaterialTheme.typography.bodyMedium)
                Text(
                    group?.title.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElawsInk,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeActions(
    browse: Browse,
    set: RoppoSet?,
    preparing: jp.nananek.elaws.ui.viewmodel.PrepareProgress?,
    onNewFolder: () -> Unit,
    onAddLaw: () -> Unit,
    onEditSet: (RoppoSet) -> Unit,
    onPrepareSet: (RoppoSet) -> Unit,
) {
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (browse is Browse.Library) {
            SecondaryButton("新規フォルダ", onNewFolder, icon = Icons.Outlined.CreateNewFolder)
            PrimaryButton("法令を追加", onAddLaw, icon = Icons.Outlined.Add)
        } else if (set != null) {
            SecondaryButton(
                if (preparing == null) "未取得を取得" else "取得中 ${preparing.done}/${preparing.total}",
                { onPrepareSet(set) },
                enabled = preparing == null,
                icon = Icons.Outlined.Download,
            )
            if (!set.readOnly) {
                SecondaryButton("編集", { onEditSet(set) }, icon = Icons.Outlined.Edit)
            }
        }
    }
}

@Composable
private fun LibraryContent(
    node: HomeFolderNode,
    allLaws: List<DownloadedLaw>,
    query: String,
    grid: Boolean,
    libraryIsEmpty: Boolean,
    onOpenFolder: (String?) -> Unit,
    onAddChild: (Folder?) -> Unit,
    onRenameFolder: (Folder) -> Unit,
    onDeleteFolder: (Folder) -> Unit,
    onOpenLaw: (DownloadedLaw) -> Unit,
    onMoveLaw: (DownloadedLaw) -> Unit,
    onDeleteLaw: (DownloadedLaw) -> Unit,
    onAddLaw: () -> Unit,
) {
    val needle = query.trim()
    val folders = node.children.filter {
        needle.isEmpty() || (it.folder?.title ?: "未分類").contains(needle, ignoreCase = true)
    }
    val laws = node.laws.filter {
        needle.isEmpty() || it.lawTitle.contains(needle, ignoreCase = true) ||
            it.lawNum.contains(needle, ignoreCase = true)
    }
    if (libraryIsEmpty) {
        EmptyState(
            icon = Icons.Outlined.MenuBook,
            title = "まだ法令がありません",
            message = "「法令を追加」から e-Gov を検索して、最初の法令をダウンロードしてください。",
            actionLabel = "法令を追加",
            onAction = onAddLaw,
        )
        return
    }
    if (folders.isEmpty() && laws.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (needle.isEmpty()) "このフォルダは空です" else "一致する法令がありません",
                style = MaterialTheme.typography.bodyLarge,
                color = ElawsMuted,
            )
            if (needle.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                PrimaryButton("法令を追加", onAddLaw, icon = Icons.Outlined.Add)
            }
        }
        return
    }
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(folders, key = { "folder-${it.path}" }) { child ->
                FolderCard(
                    node = child,
                    onOpen = { child.folder?.uuid?.let(onOpenFolder) ?: onOpenFolder(null) },
                    onAddChild = { onAddChild(child.folder) },
                    onRename = { child.folder?.let(onRenameFolder) },
                    onDelete = { child.folder?.let(onDeleteFolder) },
                )
            }
            items(laws, key = { "law-${it.uuid}" }) { law ->
                LawCard(
                    law = law,
                    autoLatest = law.autoLatest,
                    status = revisionStatus(law, allLaws),
                    onOpen = { onOpenLaw(law) },
                    onMove = { onMoveLaw(law) },
                    onDelete = { onDeleteLaw(law) },
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(folders, key = { "folder-${it.path}" }) { child ->
                FolderListRow(
                    node = child,
                    onOpen = { child.folder?.uuid?.let(onOpenFolder) ?: onOpenFolder(null) },
                    onAddChild = { onAddChild(child.folder) },
                    onRename = { child.folder?.let(onRenameFolder) },
                    onDelete = { child.folder?.let(onDeleteFolder) },
                )
            }
            items(laws, key = { "law-${it.uuid}" }) { law ->
                LawListRow(
                    law = law,
                    autoLatest = law.autoLatest,
                    status = revisionStatus(law, allLaws),
                    onOpen = { onOpenLaw(law) },
                    onMove = { onMoveLaw(law) },
                    onDelete = { onDeleteLaw(law) },
                )
            }
        }
    }
}

@Composable
private fun FolderListRow(
    node: HomeFolderNode,
    onOpen: () -> Unit,
    onAddChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Folder, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                node.folder?.title ?: "未分類",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${node.children.size} フォルダ · ${node.laws.size} 法令",
                style = MaterialTheme.typography.bodySmall,
                color = ElawsMuted,
            )
        }
        if (!node.synthetic) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "フォルダ操作", tint = ElawsMuted)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("子フォルダを追加") },
                        leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                        onClick = { menu = false; onAddChild() },
                    )
                    DropdownMenuItem(
                        text = { Text("名前変更") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = { menu = false; onRename() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("削除", color = ElawsDanger) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    node: HomeFolderNode,
    onOpen: () -> Unit,
    onAddChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ElawsCard(onClick = onOpen, modifier = Modifier.heightIn(min = 92.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.weight(1f))
                if (!node.synthetic) {
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "フォルダ操作", tint = ElawsMuted)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("子フォルダを追加") },
                                onClick = { menu = false; onAddChild() },
                            )
                            DropdownMenuItem(
                                text = { Text("名前変更") },
                                onClick = { menu = false; onRename() },
                            )
                            DropdownMenuItem(
                                text = { Text("削除", color = ElawsDanger) },
                                onClick = { menu = false; onDelete() },
                            )
                        }
                    }
                }
            }
            Text(
                node.folder?.title ?: "未分類",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${node.children.size} フォルダ · ${node.laws.size} 法令",
                style = MaterialTheme.typography.bodySmall,
                color = ElawsMuted,
            )
        }
    }
}

@Composable
private fun LawListRow(
    law: DownloadedLaw,
    autoLatest: Boolean,
    status: RevisionStatus?,
    onOpen: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                law.lawTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    law.lawNum,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                if (autoLatest) {
                    AutoLatestBadge()
                } else if (status != null) {
                    RevisionBadge(status)
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "法令操作", tint = ElawsMuted)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("フォルダへ移動") },
                    leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                    onClick = { menu = false; onMove() },
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("削除", color = ElawsDanger) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun LawCard(
    law: DownloadedLaw,
    autoLatest: Boolean,
    status: RevisionStatus?,
    onOpen: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ElawsCard(onClick = onOpen, modifier = Modifier.heightIn(min = 92.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "法令操作", tint = ElawsMuted)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("フォルダへ移動") },
                            onClick = { menu = false; onMove() },
                        )
                        DropdownMenuItem(
                            text = { Text("削除", color = ElawsDanger) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
            Text(
                law.lawTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    law.lawNum,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                if (autoLatest) {
                    AutoLatestBadge()
                } else if (status != null) {
                    RevisionBadge(status)
                }
            }
        }
    }
}

@Composable
private fun SetGroupsContent(
    set: RoppoSet,
    laws: List<DownloadedLaw>,
    query: String,
    onOpenGroup: (RoppoGroup) -> Unit,
) {
    val needle = query.trim()
    val groups = set.groups.filter {
        needle.isEmpty() || it.title.contains(needle, ignoreCase = true)
    }
    if (groups.isEmpty()) {
        Text(
            if (needle.isEmpty()) "グループがありません" else "一致するグループがありません",
            style = MaterialTheme.typography.bodyLarge,
            color = ElawsMuted,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(groups, key = { it.uuid }) { group ->
            val downloaded = group.items.count { findDownloadedLaw(laws, it.lawTitle) != null }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenGroup(group) }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "$downloaded / ${group.items.size} 法令を取得済み",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElawsMuted,
                    )
                }
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = ElawsMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SetGroupContent(
    set: RoppoSet,
    items: List<RoppoItem>,
    laws: List<DownloadedLaw>,
    query: String,
    official: Boolean,
    busyTitle: String?,
    onOpenItem: (RoppoItem) -> Unit,
    onShowRevisions: (RoppoItem) -> Unit,
) {
    val needle = query.trim()
    val visible = items.filter {
        needle.isEmpty() || it.lawTitle.contains(needle, ignoreCase = true)
    }
    if (visible.isEmpty()) {
        Text(
            if (needle.isEmpty()) "法令がありません" else "一致する法令がありません",
            style = MaterialTheme.typography.bodyLarge,
            color = ElawsMuted,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(visible, key = { it.uuid }) { item ->
            val autoLatest = official || item.autoLatest
            val downloaded = if (autoLatest) {
                findLatestDownloadedLaw(laws, item.lawTitle)
            } else {
                item.lawId?.let { id -> laws.firstOrNull { it.filename == id } }
                    ?: findLatestDownloadedLaw(laws, item.lawTitle)
            }
            val status = if (autoLatest) null else revisionStatus(downloaded, laws)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        enabled = busyTitle == null,
                        onClick = { onOpenItem(item) },
                        onLongClick = { onShowRevisions(item) },
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.lawTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (downloaded != null) "取得済み" else "未取得",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (downloaded != null) ElawsMuted else ElawsDanger,
                        )
                        if (autoLatest) {
                            Spacer(Modifier.width(6.dp))
                            AutoLatestBadge()
                        } else if (status != null) {
                            Spacer(Modifier.width(6.dp))
                            RevisionBadge(status)
                        }
                    }
                }
                if (busyTitle == item.lawTitle) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = ElawsAccent,
                    )
                } else {
                    Text(
                        if (downloaded != null) "開く" else "取得して開く",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElawsAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    label: String,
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
                label = { Text(label) },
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
                        val current = law.filepath.ifBlank { "/" }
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
                                Text("現在", style = MaterialTheme.typography.labelMedium, color = ElawsAccent)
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

@Composable
private fun RecentLawCard(
    law: RecentLawStore.RecentLaw,
    onOpen: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ElawsSurface,
        border = BorderStroke(1.dp, ElawsBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.History,
                contentDescription = null,
                tint = ElawsAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "前回の続き",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElawsMuted,
                )
                Text(
                    law.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Outlined.Close, contentDescription = "前回の続きを消去", tint = ElawsMuted)
            }
        }
    }
}
