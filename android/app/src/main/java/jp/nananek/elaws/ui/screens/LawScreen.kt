package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.ElawsTopAppBar
import jp.nananek.elaws.ui.components.EmptyState
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.LoadingState
import jp.nananek.elaws.ui.components.StyleChip
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.ui.theme.VisualStyles
import jp.nananek.elaws.ui.theme.styleFor
import jp.nananek.elaws.ui.viewmodel.LawViewModel
import jp.nananek.elaws.util.LawLine
import jp.nananek.elaws.util.LawSearchResult
import jp.nananek.elaws.util.anchorLabel
import jp.nananek.elaws.util.annotatedLine
import jp.nananek.elaws.util.searchLawLines
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun LawScreen(
    repository: ElawsRepository,
    lawId: String,
    initialAnchor: String?,
    onBack: () -> Unit,
) {
    val vm: LawViewModel = viewModel(factory = LawViewModel.factory(repository, lawId))
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var actionLine by remember { mutableStateOf<LawLine?>(null) }
    var showToc by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    fun scrollToAnchor(anchor: String) {
        val document = state.document ?: return
        val index = resolveAnchorIndex(document.anchorIndex, anchor) ?: return
        scope.launch { listState.animateScrollToItem(index) }
    }

    LaunchedEffect(initialAnchor, state.document) {
        if (initialAnchor != null && state.document != null) {
            scrollToAnchor(initialAnchor)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.consumeMessage()
        }
    }

    Scaffold(
        containerColor = ElawsBg,
        topBar = {
            ElawsTopAppBar(
                title = state.body?.lawTitle ?: "法令",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showSearch = true }) {
                        Icon(Icons.Outlined.Search, contentDescription = "法令内検索")
                    }
                    IconButton(onClick = { showToc = true }) {
                        Icon(Icons.Outlined.FormatListBulleted, contentDescription = "目次")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))
            state.error != null -> Column(Modifier.padding(padding).padding(16.dp)) {
                ErrorBanner(state.error!!, onRetry = vm::load)
            }
            state.document == null -> EmptyState(
                icon = Icons.Outlined.MenuBook,
                title = "本文がありません",
                message = "法令を再ダウンロードしてください。",
                actionLabel = "再読み込み",
                onAction = vm::load,
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp),
            ) {
                item {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        state.body?.let {
                            Text(
                                it.lawNum,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ElawsMuted,
                            )
                            it.enforcementDate?.let { date ->
                                Text(
                                    "$date 施行",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ElawsMuted,
                                )
                            }
                        }
                    }
                }

                itemsIndexed(
                    state.document!!.lines,
                    key = { index, line -> "${line.anchor}-$index" },
                ) { _, line ->
                    val selectionsForLine = state.selections.filter {
                        it.startAnchor == line.anchor && !it.isDeleted
                    }
                    LawLineRow(
                        line = line,
                        selections = state.selections,
                        onClick = {
                            if (line.isSentence || selectionsForLine.isNotEmpty()) actionLine = line
                        },
                        onLongClick = { actionLine = line },
                    )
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
                    itemsIndexed(state.document!!.toc, key = { i, e -> "${e.anchor}-$i" }) { _, entry ->
                        Text(
                            entry.title,
                            style = when (entry.level) {
                                0 -> MaterialTheme.typography.titleMedium
                                1, 2 -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                                else -> MaterialTheme.typography.bodyLarge
                            },
                            color = if (entry.level <= 2) ElawsInk else ElawsMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = (16 + entry.level.coerceAtMost(5) * 12).dp,
                                    end = 20.dp,
                                    top = 8.dp,
                                    bottom = 8.dp,
                                )
                                .combinedClickable(
                                    onClick = {
                                        showToc = false
                                        scope.launch { listState.animateScrollToItem(entry.index) }
                                    },
                                    onLongClick = {},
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
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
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
                    Text(
                        "1文字以上入力してください",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                } else if (results.isEmpty()) {
                    Text(
                        "一致する条文がありません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(results, key = { i, r -> "${r.anchor}-$i" }) { _, result ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                tonalElevation = 0.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            showSearch = false
                                            scope.launch { listState.animateScrollToItem(result.index) }
                                        },
                                        onLongClick = {},
                                    ),
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        result.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElawsMuted,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        result.snippet,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val line = actionLine
    if (line != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val lineSelections = state.selections.filter { it.startAnchor == line.anchor && !it.isDeleted }
        val lineBookmarks = state.bookmarks.filter { it.anchor == line.anchor }
        ModalBottomSheet(
            onDismissRequest = { actionLine = null },
            sheetState = sheetState,
            containerColor = ElawsBg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    anchorLabel(line.anchor),
                    style = MaterialTheme.typography.labelMedium,
                    color = ElawsMuted,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    line.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))

                if (line.isSentence) {
                    Text("ハイライト", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VisualStyles.forEach { style ->
                            StyleChip(style = style) {
                                vm.createHighlight(line, style.style)
                                actionLine = null
                            }
                        }
                    }
                    if (lineSelections.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        lineSelections.forEach { selection ->
                            SelectionRow(
                                selection = selection,
                                onDelete = {
                                    vm.deleteSelection(selection.uuid)
                                    actionLine = null
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                Text("ブックマーク", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            vm.createBookmark(line)
                            actionLine = null
                        },
                    ) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("この位置を保存")
                    }
                }
                lineBookmarks.forEach { bookmark ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            bookmark.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElawsMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = {
                                vm.deleteBookmark(bookmark.uuid)
                                actionLine = null
                            },
                        ) {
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
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LawLineRow(
    line: LawLine,
    selections: List<SelectionObject>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val textStyle = when (line.kind) {
        "lawTitle" -> MaterialTheme.typography.displaySmall
        "part" -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        "chapter" -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        "section", "subsection", "division" -> MaterialTheme.typography.titleMedium
        "articleTitle" -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        "articleCaption", "enactStatement", "paragraphNum" -> MaterialTheme.typography.bodyMedium
        "itemTitle" -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
        else -> MaterialTheme.typography.bodyLarge
    }.copy(fontFamily = FontFamily.Serif)
    val color = when (line.kind) {
        "articleCaption", "enactStatement", "paragraphNum" -> ElawsMuted
        else -> ElawsInk
    }
    val horizontal = 20.dp + (line.depth * 12).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(
                start = horizontal,
                end = 20.dp,
                top = when (line.kind) {
                    "lawTitle" -> 8.dp
                    "part" -> 28.dp
                    "chapter" -> 20.dp
                    "section", "subsection", "division", "articleTitle" -> 12.dp
                    else -> 2.dp
                },
                bottom = when (line.kind) {
                    "lawTitle", "part", "chapter" -> 8.dp
                    else -> 2.dp
                },
            ),
    ) {
        Text(
            text = annotatedLine(line, selections),
            style = textStyle,
            color = color,
        )
    }
}

@Composable
private fun SelectionRow(selection: SelectionObject, onDelete: () -> Unit) {
    val style = styleFor(selection.style)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(20.dp)
                .height(20.dp)
                .background(style?.color ?: ElawsSurfaceMuted, MaterialTheme.shapes.extraSmall),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "ハイライト: ${style?.label ?: selection.style}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "ハイライトを削除",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun resolveAnchorIndex(index: Map<String, Int>, anchor: String): Int? {
    index[anchor]?.let { return it }
    var current = anchor
    while (true) {
        val next = current.substringBeforeLast('/', missingDelimiterValue = "")
        if (next.isEmpty() || next == current) break
        index[next]?.let { return it }
        current = next
    }
    return null
}
