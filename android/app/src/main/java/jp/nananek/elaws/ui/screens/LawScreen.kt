package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Toc
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.Bookmark
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.ElawsTopAppBar
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LawBodyView
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.components.StyleChip
import jp.nananek.elaws.ui.components.showBrief
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsDangerSoft
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.ui.theme.RevisionStyles
import jp.nananek.elaws.ui.theme.VisualStyles
import jp.nananek.elaws.ui.theme.styleFor
import jp.nananek.elaws.ui.theme.tagColor
import jp.nananek.elaws.ui.viewmodel.LawViewModel
import jp.nananek.elaws.ui.viewmodel.RoppoViewModel
import jp.nananek.elaws.ui.viewmodel.TabsViewModel
import jp.nananek.elaws.util.LawSearchResult
import jp.nananek.elaws.util.LawSelectionAction
import jp.nananek.elaws.util.LawSelectionRange
import jp.nananek.elaws.util.RevisionStatus
import jp.nananek.elaws.util.anchorLabel
import jp.nananek.elaws.util.searchLawLines
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LawScreen(
    repository: ElawsRepository,
    lawId: String,
    initialAnchor: String?,
    auto: Boolean = false,
    tabsViewModel: TabsViewModel,
    roppoViewModel: RoppoViewModel,
    onOpenLaw: (String) -> Unit,
    onOpenTabs: () -> Unit,
    onLawOpened: (lawId: String, title: String) -> Unit,
    onBack: () -> Unit,
) {
    val vm: LawViewModel = viewModel(factory = LawViewModel.factory(repository, lawId))
    val state by vm.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var bodyView by remember { mutableStateOf<LawBodyView?>(null) }
    var bodyRendered by remember(lawId) { mutableStateOf(false) }

    var pendingHighlight by remember { mutableStateOf<LawSelectionRange?>(null) }
    var tagTargetAnchor by remember { mutableStateOf<String?>(null) }
    var showToc by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showHighlights by rememberSaveable { mutableStateOf(false) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var showRevisions by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var revealHidden by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingStyleFor by remember { mutableStateOf<SelectionObject?>(null) }
    var editingNotesFor by remember { mutableStateOf<SelectionObject?>(null) }
    var notesDraft by remember { mutableStateOf("") }

    LaunchedEffect(state.loading) {
        if (state.loading) bodyRendered = false
    }

    LaunchedEffect(state.body?.lawId) {
        bodyRendered = false
    }

    LaunchedEffect(initialAnchor, state.body, bodyView, bodyRendered) {
        if (initialAnchor != null && state.body != null && bodyRendered) {
            bodyView?.scrollToAnchor(initialAnchor)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        vm.consumeMessage()
        scope.launch { snackbar.showBrief(message) }
    }

    LaunchedEffect(editingNotesFor) {
        notesDraft = editingNotesFor?.notes.orEmpty()
    }

    LaunchedEffect(state.body?.lawTitle) {
        val title = state.body?.lawTitle
        if (!title.isNullOrBlank()) {
            tabsViewModel.open(lawId, title)
            onLawOpened(lawId, title)
        }
    }

    Scaffold(
        containerColor = ElawsBg,
        topBar = {
            ElawsTopAppBar(
                title = state.body?.lawTitle ?: "法令",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onOpenTabs) {
                        Icon(Icons.Outlined.Tab, contentDescription = "タブ")
                    }
                    IconButton(onClick = { showToc = true }) {
                        Icon(Icons.AutoMirrored.Outlined.Toc, contentDescription = "目次")
                    }
                    val hasHidden = state.selections.any { it.style == 104 && !it.isDeleted }
                    if (hasHidden) {
                        IconButton(onClick = { revealHidden = !revealHidden }) {
                            Icon(
                                if (revealHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (revealHidden) "暗記隠しを隠す" else "暗記隠しを表示",
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showMore = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "その他")
                        }
                        DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                            DropdownMenuItem(
                                text = { Text("条文ジャンプ") },
                                leadingIcon = { Icon(Icons.Outlined.Dialpad, contentDescription = null) },
                                onClick = { showMore = false; showJump = true },
                            )
                            DropdownMenuItem(
                                text = { Text("改正履歴") },
                                leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) },
                                onClick = { showMore = false; showRevisions = true },
                            )
                            DropdownMenuItem(
                                text = { Text("ハイライト一覧") },
                                leadingIcon = { Icon(Icons.Outlined.FormatColorFill, contentDescription = null) },
                                onClick = { showMore = false; showHighlights = true },
                            )
                            if (hasHidden) {
                                DropdownMenuItem(
                                    text = { Text(if (revealHidden) "暗記隠しを隠す" else "暗記隠しを表示") },
                                    leadingIcon = {
                                        Icon(
                                            if (revealHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = { showMore = false; revealHidden = !revealHidden },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("法令を削除", color = ElawsDanger) },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger) },
                                onClick = { showMore = false; showDelete = true },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!state.loading && state.error == null && state.body != null && bodyRendered) {
                Row(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { showSearch = true },
                        modifier = Modifier.size(52.dp),
                        shape = CircleShape,
                        color = ElawsSurface,
                        contentColor = ElawsInk,
                        border = BorderStroke(1.dp, ElawsBorder),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = "法令内検索",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = { showJump = true },
                        modifier = Modifier.size(52.dp),
                        shape = CircleShape,
                        color = ElawsAccent,
                        contentColor = Color.White,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Dialpad,
                                contentDescription = "条文ジャンプ",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding), label = "本文を読み込み中…")
            state.error != null -> Column(
                Modifier
                    .padding(padding)
                    .padding(16.dp),
            ) {
                ErrorBanner(state.error!!, onRetry = vm::load)
            }
            state.body == null -> EmptyState(
                icon = Icons.Outlined.MenuBook,
                title = "本文がありません",
                message = "法令を再ダウンロードしてください。",
                actionLabel = "再読み込み",
                onAction = vm::load,
            )
            else -> {
                val body = state.body!!
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    LawHeader(
                        lawNum = body.lawNum,
                        enforcementDate = body.enforcementDate,
                        revisionStatus = state.revisionStatus,
                        auto = auto,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        AndroidView(
                            factory = { context ->
                                LawBodyView(context).also { view ->
                                    bodyView = view
                                    view.onRendered = { bodyRendered = true }
                                    view.onSelectionAction = { range, action ->
                                        when (action) {
                                            LawSelectionAction.Bookmark -> vm.createBookmark(range)
                                            LawSelectionAction.Highlight -> pendingHighlight = range
                                            LawSelectionAction.Tag -> tagTargetAnchor = range.startAnchor
                                        }
                                    }
                                }
                            },
                            update = { view ->
                                view.onRendered = { bodyRendered = true }
                                view.onSelectionAction = { range, action ->
                                    when (action) {
                                        LawSelectionAction.Bookmark -> vm.createBookmark(range)
                                        LawSelectionAction.Highlight -> pendingHighlight = range
                                        LawSelectionAction.Tag -> tagTargetAnchor = range.startAnchor
                                    }
                                }
                                view.render(body, state.selections, revealHidden, density)
                                if (view.isReady) bodyRendered = true
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (!bodyRendered) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ElawsBg.copy(alpha = 0.96f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = ElawsAccent,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        "本文を整形中…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ElawsMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showToc && state.document != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showToc = false },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "目次",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    items(state.document!!.toc, key = { "${it.anchor}-${it.index}" }) { entry ->
                        Text(
                            entry.title,
                            style = when (entry.level) {
                                0 -> MaterialTheme.typography.titleMedium
                                1, 2 -> MaterialTheme.typography.bodyLarge
                                else -> MaterialTheme.typography.bodyLarge
                            },
                            color = if (entry.level <= 2) ElawsInk else ElawsMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showToc = false
                                    bodyView?.scrollToAnchor(entry.anchor)
                                }
                                .padding(
                                    start = (16 + entry.level.coerceAtMost(5) * 12).dp,
                                    end = 20.dp,
                                    top = 8.dp,
                                    bottom = 8.dp,
                                ),
                        )
                    }
                }
            }
        }
    }

    if (showSearch) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val results: List<LawSearchResult> = remember(searchQuery, state.document) {
            state.document?.let { searchLawLines(it.lines, searchQuery) }.orEmpty()
        }
        ModalBottomSheet(
            onDismissRequest = { showSearch = false },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("法令内検索", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showSearch = false }) {
                        Icon(Icons.Outlined.Close, contentDescription = "閉じる")
                    }
                }
                ElawsTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = "検索語",
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                )
                Spacer(Modifier.height(12.dp))
                if (searchQuery.isBlank()) {
                    Text("1文字以上入力してください", style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
                } else if (results.isEmpty()) {
                    Text("一致する条文がありません", style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results, key = { "${it.anchor}-${it.index}" }) { result ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSearch = false
                                        bodyView?.scrollToAnchor(result.anchor)
                                    },
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(result.title, style = MaterialTheme.typography.labelMedium, color = ElawsMuted)
                                    Spacer(Modifier.height(4.dp))
                                    Text(result.snippet, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingHighlight != null) {
        val range = pendingHighlight!!
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pendingHighlight = null },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(anchorLabel(range.startAnchor), style = MaterialTheme.typography.labelMedium, color = ElawsMuted)
                Spacer(Modifier.height(4.dp))
                Text(
                    range.startString,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))
                Text("ハイライト", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VisualStyles.forEach { style ->
                        StyleChip(style = style) {
                            vm.createHighlight(range, style.style)
                            pendingHighlight = null
                        }
                    }
                }
            }
        }
    }

    val tagAnchor = tagTargetAnchor
    if (tagAnchor != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { tagTargetAnchor = null },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text("タグ", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(anchorLabel(tagAnchor), style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.tagEntities.forEach { entity ->
                        val existing = state.tags.firstOrNull {
                            it.anchor == tagAnchor && it.tagNumber == entity.tagNumber && !it.isDeleted
                        }
                        Surface(
                            color = if (existing != null) ElawsAccent else ElawsSurface,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, if (existing != null) ElawsAccent else ElawsSurfaceMuted),
                            modifier = Modifier.clickable {
                                if (existing != null) vm.removeTag(existing.uuid)
                                else vm.applyTag(tagAnchor, entity.tagNumber)
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .background(tagColor(entity.colorType), MaterialTheme.shapes.extraSmall),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    entity.title,
                                    color = if (existing != null) ElawsSurface else ElawsInk,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHighlights) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHighlights = false },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "ハイライト",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                if (state.selections.isEmpty()) {
                    Text(
                        "まだハイライトがありません。本文を選択して追加できます。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                        items(state.selections, key = { it.uuid }) { selection ->
                            HighlightRow(
                                selection = selection,
                                onJump = {
                                    showHighlights = false
                                    bodyView?.scrollToAnchor(selection.startAnchor)
                                },
                                onStyle = { editingStyleFor = selection },
                                onNotes = { editingNotesFor = selection },
                                onDelete = { vm.deleteSelection(selection.uuid) },
                            )
                        }
                    }
                }
            }
        }
    }

    editingStyleFor?.let { selection ->
        AlertDialog(
            onDismissRequest = { editingStyleFor = null },
            title = { Text("色を変更") },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VisualStyles.forEach { style ->
                        StyleChip(style = style, selected = style.style == selection.style) {
                            vm.updateSelectionStyle(selection.uuid, style.style)
                            editingStyleFor = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingStyleFor = null }) { Text("閉じる") }
            },
        )
    }

    editingNotesFor?.let { selection ->
        AlertDialog(
            onDismissRequest = { editingNotesFor = null },
            title = { Text("メモ") },
            text = {
                OutlinedTextField(
                    value = notesDraft,
                    onValueChange = { notesDraft = it },
                    label = { Text("このハイライトのメモ") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.updateSelectionNotes(selection.uuid, notesDraft.ifBlank { null })
                        editingNotesFor = null
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingNotesFor = null }) { Text("取消") }
            },
        )
    }

    if (showJump) {
        AnchorJumpDialog(
            documentAnchors = state.document?.anchorIndex?.keys ?: emptySet(),
            onDismiss = { showJump = false },
            onJump = { anchor ->
                showJump = false
                bodyView?.scrollToAnchor(anchor)
                scope.launch { snackbar.showBrief(anchorLabel(anchor)) }
            },
            onNotFound = {
                scope.launch { snackbar.showBrief("その条文は見つかりませんでした") }
            },
        )
    }

    if (showRevisions && state.body != null) {
        val body = state.body!!
        LawRevisionsDialog(
            repository = repository,
            roppoViewModel = roppoViewModel,
            lawId = body.lawId,
            lawTitle = body.lawTitle,
            lawNum = body.lawNum,
            onOpenLaw = { target ->
                showRevisions = false
                onOpenLaw(target)
            },
            onDismiss = { showRevisions = false },
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("法令を削除") },
            text = { Text("「${state.body?.lawTitle ?: "この法令"}」を一覧から削除します。ハイライトやブックマークは保持されます。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDelete = false
                        vm.deleteLaw(onBack)
                    },
                ) { Text("削除", color = ElawsDanger) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LawHeader(
    lawNum: String,
    enforcementDate: String?,
    revisionStatus: RevisionStatus?,
    auto: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(lawNum, style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
            enforcementDate?.let {
                Text("$it 施行", style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
            }
        }
        revisionStatus?.let {
            val colors = RevisionStyles[it] ?: RevisionStyles.getValue(RevisionStatus.Current)
            Surface(
                color = colors.first,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, colors.second),
            ) {
                Text(
                    if (auto) "${it.label}(自動)" else it.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.second,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun HighlightRow(
    selection: SelectionObject,
    onJump: () -> Unit,
    onStyle: () -> Unit,
    onNotes: () -> Unit,
    onDelete: () -> Unit,
) {
    val style = styleFor(selection.style)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onJump)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(style?.color ?: ElawsSurfaceMuted, MaterialTheme.shapes.extraSmall),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${anchorLabel(selection.startAnchor)} · ${style?.label ?: selection.style}",
                style = MaterialTheme.typography.labelMedium,
                color = ElawsMuted,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onStyle) { Text("色") }
            TextButton(onClick = onNotes) { Text("メモ") }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "削除", tint = ElawsDanger)
            }
        }
        Text(
            selection.startString.take(80),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Serif),
            color = ElawsInk,
        )
        selection.notes?.takeIf { it.isNotBlank() }?.let {
            Text("メモ: $it", style = MaterialTheme.typography.bodyMedium, color = ElawsMuted)
        }
    }
}
