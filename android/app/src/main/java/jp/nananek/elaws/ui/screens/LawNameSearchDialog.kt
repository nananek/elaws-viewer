package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.EgovLawItem
import jp.nananek.elaws.data.ElawsRepository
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

private enum class SearchScope { Set, All }

private sealed interface LawNameHit {
    val title: String

    data class SetItem(
        val lawId: String?,
        val autoLatest: Boolean,
        val groupTitle: String,
        val downloaded: Boolean,
        override val title: String,
    ) : LawNameHit

    data class TabHit(val lawId: String, override val title: String) : LawNameHit
    data class DownloadedHit(val law: DownloadedLaw) : LawNameHit {
        override val title: String get() = law.lawTitle
    }
    data class RemoteHit(val item: EgovLawItem) : LawNameHit {
        override val title: String get() = item.revision_info.law_title
    }
}

@Composable
fun LawNameSearchDialog(
    repository: ElawsRepository,
    roppoViewModel: RoppoViewModel,
    tabsViewModel: TabsViewModel,
    initialQuery: String = "",
    initialScopeAll: Boolean = false,
    onDismiss: () -> Unit,
    onOpenLaw: (String, Boolean) -> Unit,
) {
    val state by roppoViewModel.state.collectAsStateWithLifecycle()
    val tabsState by tabsViewModel.state.collectAsStateWithLifecycle()
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var scope by remember(initialScopeAll) {
        mutableStateOf(if (initialScopeAll) SearchScope.All else SearchScope.Set)
    }
    var remote by remember { mutableStateOf<List<EgovLawItem>>(emptyList()) }
    var remoteLoading by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(100)
        focus.requestFocus()
    }

    val set = state.selectedSet
    val needle = query.trim()
    val normalizedNeedle = normalizeLawTitle(needle)

    val setHits = remember(set, needle, state.laws) {
        if (needle.isEmpty() || set == null) emptyList()
        else {
            val seen = mutableSetOf<String>()
            buildList {
                set.groups.forEach { group ->
                    group.items.forEach { item ->
                        val normalized = normalizeLawTitle(item.lawTitle)
                        if (!normalized.contains(normalizedNeedle, ignoreCase = true) &&
                            !item.lawTitle.contains(needle, ignoreCase = true)
                        ) return@forEach
                        if (!seen.add(normalized)) return@forEach
                        add(
                            LawNameHit.SetItem(
                                lawId = item.lawId,
                                autoLatest = item.autoLatest,
                                groupTitle = group.title,
                                downloaded = findDownloadedLaw(state.laws, item.lawTitle) != null,
                                title = item.lawTitle,
                            ),
                        )
                    }
                }
            }
        }
    }

    val hits = remember(scope, setHits, tabsState.tabs, state.laws, remote, needle) {
        if (needle.isEmpty()) emptyList()
        else if (scope == SearchScope.Set) {
            setHits.take(50)
        } else {
            val tabHits = tabsState.tabs
                .filter { it.title.contains(needle, ignoreCase = true) }
                .map { LawNameHit.TabHit(it.lawId, it.title) }
            val downloadedHits = state.laws
                .filter {
                    it.lawTitle.contains(needle, ignoreCase = true) &&
                        tabsState.tabs.none { tab -> tab.lawId == it.filename }
                }
                .map { LawNameHit.DownloadedHit(it) }
            val downloaded = mutableSetOf<String>()
            state.laws.forEach { downloaded.add(it.filename) }
            tabsState.tabs.forEach { downloaded.add(it.lawId) }
            val remoteHits = remote
                .filter { it.law_info.law_id !in downloaded }
                .take(20)
                .map { LawNameHit.RemoteHit(it) }
            tabHits + downloadedHits + remoteHits
        }
    }

    LaunchedEffect(query, scope) {
        if (scope != SearchScope.All || needle.length < 2) {
            remote = emptyList()
            remoteLoading = false
            return@LaunchedEffect
        }
        delay(300)
        remoteLoading = true
        remote = runCatching { repository.searchLaws(needle) }.getOrDefault(emptyList())
        remoteLoading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = ElawsBg) {
            Scaffold(
                containerColor = ElawsBg,
                topBar = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "閉じる")
                        }
                        Text(
                            "法令名検索",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                    }
                },
            ) { padding ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ScopeChip(
                            label = (set?.name ?: "六法セット") + "内",
                            selected = scope == SearchScope.Set,
                            onClick = { scope = SearchScope.Set },
                        )
                        ScopeChip(
                            label = "e-Gov全体",
                            selected = scope == SearchScope.All,
                            onClick = { scope = SearchScope.All },
                        )
                    }

                    ElawsTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = if (scope == SearchScope.Set) "現在の六法セット内を検索" else "タブ / 既ダウンロード / e-Gov から検索",
                        leadingIcon = {
                            Icon(Icons.Outlined.Search, contentDescription = null, tint = ElawsMuted)
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .focusRequester(focus),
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
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (hits.isEmpty() && needle.isNotEmpty()) {
                            item {
                                Column(Modifier.padding(vertical = 16.dp)) {
                                    Text(
                                        if (scope == SearchScope.Set) {
                                            "現在のセットに「$needle」はありません。"
                                        } else if (remoteLoading) {
                                            "検索中…"
                                        } else {
                                            "一致する法令がありません"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ElawsMuted,
                                    )
                                    if (scope == SearchScope.Set) {
                                        TextButton(onClick = { scope = SearchScope.All }) {
                                            Text("e-Gov全体を検索", color = ElawsAccent)
                                        }
                                    }
                                }
                            }
                        }
                        if (scope == SearchScope.All && remoteLoading && hits.isNotEmpty()) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ElawsAccent,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("e-Gov を検索中…", style = MaterialTheme.typography.bodySmall, color = ElawsMuted)
                                }
                            }
                        }
                        items(
                            hits,
                            key = { hit ->
                                when (hit) {
                                    is LawNameHit.SetItem -> "set:${hit.title}"
                                    is LawNameHit.TabHit -> "tab:${hit.lawId}"
                                    is LawNameHit.DownloadedHit -> "dl:${hit.law.filename}"
                                    is LawNameHit.RemoteHit -> "remote:${hit.item.law_info.law_id}"
                                }
                            },
                        ) { hit ->
                            LawNameHitRow(
                                hit = hit,
                                busy = state.busyTitle == hit.title,
                                onOpen = {
                                    when (hit) {
                                        is LawNameHit.SetItem -> roppoViewModel.openItem(
                                            hit.title,
                                            hit.lawId,
                                            latest = state.selectedSet?.readOnly == true || hit.autoLatest,
                                        ) { lawId, auto ->
                                            onOpenLaw(lawId, auto)
                                            onDismiss()
                                        }
                                        is LawNameHit.TabHit -> {
                                            onOpenLaw(hit.lawId, false)
                                            onDismiss()
                                        }
                                        is LawNameHit.DownloadedHit -> {
                                            onOpenLaw(hit.law.filename, false)
                                            onDismiss()
                                        }
                                        is LawNameHit.RemoteHit -> roppoViewModel.openItem(
                                            hit.item.revision_info.law_title,
                                            hit.item.law_info.law_id,
                                        ) { lawId, auto ->
                                            onOpenLaw(lawId, auto)
                                            onDismiss()
                                        }
                                    }
                                },
                                onTemporary = if (hit is LawNameHit.RemoteHit) {
                                    {
                                        roppoViewModel.openTemporary(
                                            hit.item.revision_info.law_title,
                                            hit.item.law_info.law_id,
                                        ) { lawId, _ ->
                                            onOpenLaw(lawId, false)
                                            onDismiss()
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) ElawsAccentSoft else ElawsSurface,
        border = BorderStroke(1.dp, if (selected) ElawsAccent else ElawsBorder),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) ElawsAccent else ElawsMuted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun LawNameHitRow(
    hit: LawNameHit,
    busy: Boolean,
    onOpen: () -> Unit,
    onTemporary: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElawsSurface, RoundedCornerShape(8.dp))
            .clickable(enabled = !busy, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (hit) {
                        is LawNameHit.SetItem -> "セット"
                        is LawNameHit.TabHit -> "タブ"
                        is LawNameHit.DownloadedHit -> "既DL"
                        is LawNameHit.RemoteHit -> "e-Gov"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ElawsMuted,
                    modifier = Modifier
                        .background(ElawsAccentSoft, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    hit.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            when (hit) {
                is LawNameHit.SetItem -> Text(
                    "${hit.groupTitle} · ${if (hit.downloaded) "取得済み" else "未取得"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hit.downloaded) ElawsMuted else ElawsDanger,
                )
                is LawNameHit.DownloadedHit -> Text(
                    hit.law.lawNum,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is LawNameHit.RemoteHit -> Text(
                    hit.item.law_info.law_num +
                        (hit.item.revision_info.amendment_enforcement_date?.let { " ($it 施行)" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = ElawsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is LawNameHit.TabHit -> Unit
            }
        }
        if (busy) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ElawsAccent,
            )
        } else if (onTemporary != null) {
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onTemporary) {
                Text("タブで開くだけ", style = MaterialTheme.typography.labelSmall, color = ElawsAccent)
            }
        }
    }
}
