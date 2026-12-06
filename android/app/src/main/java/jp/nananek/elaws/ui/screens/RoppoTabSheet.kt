package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.nananek.elaws.data.RoppoGroup
import jp.nananek.elaws.data.RoppoItem
import jp.nananek.elaws.data.RoppoSet
import jp.nananek.elaws.data.UserTab
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface
import jp.nananek.elaws.ui.viewmodel.RoppoViewModel
import jp.nananek.elaws.ui.viewmodel.TabsViewModel
import jp.nananek.elaws.util.findDownloadedLaw
import jp.nananek.elaws.util.normalizeLawTitle
import kotlinx.coroutines.delay

private sealed interface TabRow {
    data class Header(val group: RoppoGroup, val expanded: Boolean) : TabRow
    data class Item(val group: RoppoGroup, val item: RoppoItem) : TabRow
    data class Temporary(val tab: UserTab) : TabRow
    data object SectionTitle : TabRow
}

private fun tabRowKey(row: TabRow): String = when (row) {
    is TabRow.Header -> "header-${row.group.uuid}"
    is TabRow.Item -> "item-${row.group.uuid}-${row.item.uuid}"
    is TabRow.Temporary -> "temporary-${row.tab.lawId}"
    TabRow.SectionTitle -> "section-temporary"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoppoTabSheet(
    roppoViewModel: RoppoViewModel,
    tabsViewModel: TabsViewModel,
    currentLawId: String?,
    onOpenLaw: (String, Boolean) -> Unit,
    onSearchAll: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by roppoViewModel.state.collectAsStateWithLifecycle()
    val tabsState by tabsViewModel.state.collectAsStateWithLifecycle()
    val set = state.selectedSet ?: return
    var query by remember { mutableStateOf("") }
    val needle = query.trim()
    val tabs = tabsState.tabs
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()

    val currentTitle = state.laws.firstOrNull { it.filename == currentLawId }?.lawTitle
        ?: tabs.firstOrNull { it.lawId == currentLawId }?.title

    val setTitles = remember(set) {
        set.groups.flatMap { group -> group.items.map { normalizeLawTitle(it.lawTitle) } }.toSet()
    }
    val temporaryTabs = tabs.filter { tab ->
        val title = state.laws.firstOrNull { it.filename == tab.lawId }?.lawTitle ?: tab.title
        normalizeLawTitle(title) !in setTitles
    }.filter { tab ->
        needle.isEmpty() || tab.title.contains(needle, ignoreCase = true) ||
            (state.laws.firstOrNull { it.filename == tab.lawId }?.lawTitle?.contains(needle, ignoreCase = true) == true)
    }

    var expanded by remember(set.uuid) {
        mutableStateOf(
            set.groups.filter { group ->
                currentTitle != null && group.items.any {
                    normalizeLawTitle(it.lawTitle) == normalizeLawTitle(currentTitle)
                }
            }.map { it.uuid }.toSet(),
        )
    }
    LaunchedEffect(currentTitle, set.uuid) {
        if (currentTitle == null) return@LaunchedEffect
        val group = set.groups.firstOrNull { group ->
            group.items.any { normalizeLawTitle(it.lawTitle) == normalizeLawTitle(currentTitle) }
        } ?: return@LaunchedEffect
        expanded = expanded + group.uuid
    }

    val rows = remember(set, temporaryTabs, expanded, currentTitle, needle) {
        buildList<TabRow> {
            if (temporaryTabs.isNotEmpty()) {
                add(TabRow.SectionTitle)
                temporaryTabs.forEach { add(TabRow.Temporary(it)) }
            }
            set.groups.forEach { group ->
                val items = if (needle.isEmpty()) {
                    group.items
                } else {
                    group.items.filter { it.lawTitle.contains(needle, ignoreCase = true) }
                }
                if (items.isEmpty()) return@forEach
                val isExpanded = needle.isNotEmpty() || group.uuid in expanded
                add(TabRow.Header(group, isExpanded))
                if (isExpanded) {
                    items.forEach { add(TabRow.Item(group, it)) }
                }
            }
        }
    }
    val activeIndex = rows.indexOfFirst { row ->
        when (row) {
            is TabRow.Temporary -> row.tab.lawId == currentLawId
            is TabRow.Item -> currentTitle != null &&
                normalizeLawTitle(row.item.lawTitle) == normalizeLawTitle(currentTitle)
            else -> false
        }
    }
    var didAutoScroll by remember(set.uuid, currentLawId) { mutableStateOf(false) }
    LaunchedEffect(activeIndex, didAutoScroll, needle) {
        if (didAutoScroll || activeIndex < 0 || needle.isNotEmpty()) return@LaunchedEffect
        delay(60)
        val half = listState.layoutInfo.viewportSize.height / 2
        listState.scrollToItem(activeIndex, -half)
        didAutoScroll = true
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
                Text(
                    "タブ",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "閉じる")
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(state.sets, key = { it.uuid }) { candidate ->
                    val selected = candidate.uuid == set.uuid
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) ElawsAccentSoft else ElawsSurface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (selected) ElawsAccent else ElawsBorder,
                        ),
                        modifier = Modifier.clickable { roppoViewModel.selectSet(candidate.uuid) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                candidate.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) ElawsAccent else ElawsMuted,
                            )
                            if (candidate.readOnly) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "固定",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElawsMuted,
                                )
                            }
                        }
                    }
                }
            }

            ElawsTextField(
                value = query,
                onValueChange = { query = it },
                label = "法令名で検索",
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            if (state.message != null) {
                Text(
                    state.message!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsDanger,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                items(rows, key = { tabRowKey(it) }) { row ->
                    when (row) {
                        is TabRow.SectionTitle -> Text(
                            "一時タブ",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElawsMuted,
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
                        )
                        is TabRow.Temporary -> TemporaryTabRow(
                            tab = row.tab,
                            active = row.tab.lawId == currentLawId,
                            onOpen = { onOpenLaw(row.tab.lawId, false) },
                            onClose = { tabsViewModel.close(row.tab.lawId) },
                        )
                        is TabRow.Header -> {
                            val groupActive = currentTitle != null && row.group.items.any {
                                normalizeLawTitle(it.lawTitle) == normalizeLawTitle(currentTitle)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (groupActive) ElawsAccentSoft.copy(alpha = 0.5f) else ElawsBg,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable {
                                        if (needle.isEmpty()) {
                                            expanded = if (row.group.uuid in expanded) {
                                                expanded - row.group.uuid
                                            } else {
                                                expanded + row.group.uuid
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = ElawsMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .then(
                                            if (row.expanded) Modifier.rotate(90f) else Modifier,
                                        ),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = ElawsAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    row.group.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${row.group.items.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElawsMuted,
                                )
                            }
                        }
                        is TabRow.Item -> {
                            val downloaded = findDownloadedLaw(state.laws, row.item.lawTitle)
                            val active = currentTitle != null &&
                                normalizeLawTitle(row.item.lawTitle) == normalizeLawTitle(currentTitle)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 36.dp)
                                    .background(
                                        if (active) ElawsAccentSoft else ElawsBg,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable(enabled = state.busyTitle == null) {
                                        roppoViewModel.openItem(
                                            row.item.lawTitle,
                                            row.item.lawId,
                                            latest = set.readOnly || row.item.autoLatest,
                                        ) { lawId, auto ->
                                            onOpenLaw(lawId, auto)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.MenuBook,
                                    contentDescription = null,
                                    tint = if (active) ElawsAccent else ElawsMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    row.item.lawTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) ElawsAccent else ElawsInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.busyTitle == row.item.lawTitle) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ElawsAccent,
                                    )
                                } else {
                                    Text(
                                        if (downloaded != null) "取得済み" else "未取得",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (downloaded != null) ElawsMuted else ElawsDanger,
                                    )
                                }
                            }
                        }
                    }
                }
                if (needle.isNotEmpty()) {
                    item {
                        val hasItems = rows.any { it is TabRow.Item }
                        androidx.compose.material3.TextButton(
                            onClick = { onSearchAll(needle) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (hasItems) "e-Gov 全体でも検索" else "e-Gov 全体で「$needle」を検索",
                                color = ElawsAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemporaryTabRow(
    tab: UserTab,
    active: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (active) ElawsAccentSoft else ElawsBg,
                RoundedCornerShape(6.dp),
            )
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tab.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) ElawsAccent else ElawsInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(vertical = 12.dp),
        )
        IconButton(onClick = onClose) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "タブを閉じる: ${tab.title}",
                tint = ElawsMuted,
            )
        }
    }
}
