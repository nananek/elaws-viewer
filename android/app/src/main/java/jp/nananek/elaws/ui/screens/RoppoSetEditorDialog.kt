package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.RoppoGroupInput
import jp.nananek.elaws.data.RoppoItemInput
import jp.nananek.elaws.data.RoppoSet
import jp.nananek.elaws.ui.components.ElawsTopAppBar
import jp.nananek.elaws.ui.components.AutoLatestBadge
import jp.nananek.elaws.ui.components.RevisionBadge
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsDangerSoft
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.util.RevisionStatus
import jp.nananek.elaws.util.computeRevisionStatus
import jp.nananek.elaws.util.findDownloadedLaw

private data class EditItem(
    val key: String,
    val title: String,
    val lawId: String?,
    val autoLatest: Boolean = false,
)

private data class EditGroup(
    val key: String,
    val title: String,
    val items: List<EditItem>,
)

private fun latestRevision(laws: List<DownloadedLaw>, title: String): DownloadedLaw? {
    val matches = laws.filter { it.lawTitle == title }
    if (matches.size <= 1) return matches.firstOrNull()
    val siblings = matches.map { it.filename }
    return matches.firstOrNull {
        computeRevisionStatus(it.filename, siblings) == RevisionStatus.Current
    } ?: matches.first()
}

/**
 * カスタム六法セットの編集画面。Web の RoppoSetEditor と同じく、グループと
 * 法令を追加・削除できる。公式セットは読み取り専用なのでこの画面を開かない。
 */
@Composable
fun RoppoSetEditorDialog(
    set: RoppoSet,
    laws: List<DownloadedLaw>,
    onDismiss: () -> Unit,
    onSave: (name: String, groups: List<RoppoGroupInput>) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(set.uuid) { mutableStateOf(set.name) }
    var groups by remember(set.uuid) {
        mutableStateOf(
            set.groups.map { group ->
                EditGroup(
                    key = group.uuid.ifBlank { "group-${group.title}" },
                    title = group.title,
                    items = group.items.mapIndexed { index, item ->
                        EditItem(
                            key = item.uuid.ifBlank { "item-${group.uuid}-$index" },
                            title = item.lawTitle,
                            lawId = item.lawId,
                            autoLatest = item.autoLatest,
                        )
                    },
                )
            },
        )
    }
    val drafts = remember { mutableStateMapOf<String, String>() }
    var confirmDelete by remember { mutableStateOf(false) }

    fun addItem(groupKey: String, title: String, lawId: String? = null, autoLatest: Boolean = false) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        val law = lawId?.let { id -> laws.firstOrNull { it.filename == id } }
        groups = groups.map { group ->
            if (group.key != groupKey) {
                group
            } else {
                group.copy(
                    items = group.items + EditItem(
                        key = "new-${System.nanoTime()}",
                        title = law?.lawTitle ?: trimmed,
                        lawId = law?.filename ?: lawId,
                        autoLatest = autoLatest,
                    ),
                )
            }
        }
        drafts[groupKey] = ""
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = ElawsBg) {
            Scaffold(
                containerColor = ElawsBg,
                topBar = {
                    ElawsTopAppBar(
                        title = "セットを編集",
                        onBack = onDismiss,
                        actions = {
                            TextButton(onClick = {
                                onSave(
                                    name.trim().ifBlank { set.name },
                                    groups
                                        .filter { it.title.isNotBlank() }
                                        .map { group ->
                                            RoppoGroupInput(
                                                title = group.title.trim(),
                                                items = group.items.map {
                                                    RoppoItemInput(
                                                        lawTitle = it.title,
                                                        lawId = if (it.autoLatest) null else it.lawId,
                                                        autoLatest = it.autoLatest,
                                                    )
                                                },
                                            )
                                        },
                                )
                            }) {
                                Text("保存", color = ElawsAccent)
                            }
                        },
                    )
                },
            ) { padding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("セット名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    items(groups, key = { it.key }) { group ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ElawsSurface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, ElawsBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = group.title,
                                        onValueChange = { value ->
                                            groups = groups.map {
                                                if (it.key == group.key) it.copy(title = value) else it
                                            }
                                            if (value.isEmpty()) drafts[group.key] = drafts[group.key].orEmpty()
                                        },
                                        label = { Text("グループ名") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(onClick = {
                                        groups = groups.filterNot { it.key == group.key }
                                    }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "グループを削除",
                                            tint = ElawsDanger,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                group.items.forEach { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(ElawsSurfaceMuted, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Outlined.MenuBook,
                                            contentDescription = null,
                                            tint = ElawsAccent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        if (item.autoLatest) {
                                            AutoLatestBadge(
                                                modifier = Modifier.clickable {
                                                    groups = groups.map {
                                                        if (it.key == group.key) {
                                                            it.copy(items = it.items.map { row ->
                                                                if (row.key == item.key) row.copy(autoLatest = false) else row
                                                            })
                                                        } else {
                                                            it
                                                        }
                                                    }
                                                },
                                            )
                                        } else {
                                            Text(
                                                "自動",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElawsMuted,
                                                modifier = Modifier
                                                    .background(ElawsSurfaceMuted, RoundedCornerShape(4.dp))
                                                    .clickable {
                                                        groups = groups.map {
                                                            if (it.key == group.key) {
                                                                it.copy(items = it.items.map { row ->
                                                                    if (row.key == item.key) row.copy(autoLatest = true) else row
                                                                })
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                    }
                                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                            val itemLaw = item.lawId?.let { id ->
                                                laws.firstOrNull { it.filename == id }
                                            }
                                            if (itemLaw != null) {
                                                Spacer(Modifier.width(4.dp))
                                                RevisionBadge(
                                                    computeRevisionStatus(
                                                        itemLaw.filename,
                                                        laws.filter { it.lawNum == itemLaw.lawNum }
                                                            .map { it.filename },
                                                    ),
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                groups = groups.map {
                                                    if (it.key == group.key) {
                                                        it.copy(items = it.items.filterNot { row -> row.key == item.key })
                                                    } else {
                                                        it
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "${item.title} を削除",
                                                tint = ElawsMuted,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                }

                                val draft = drafts[group.key].orEmpty()
                                val suggestions = remember(draft, laws) {
                                    if (draft.isBlank()) emptyList()
                                    else laws.filter { it.lawTitle.contains(draft, ignoreCase = true) }.take(5)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = draft,
                                        onValueChange = { drafts[group.key] = it },
                                        label = { Text("法令名を入力して追加") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(
                                        onClick = { addItem(group.key, latestRevision(laws, draft)?.lawTitle ?: draft, latestRevision(laws, draft)?.filename) },
                                        enabled = draft.isNotBlank(),
                                    ) {
                                        Text("追加")
                                    }
                                }
                                if (suggestions.isNotEmpty()) {
                                    suggestions.forEach { law ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { addItem(group.key, law.lawTitle, law.filename) }
                                                .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                law.lawTitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ElawsAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            RevisionBadge(
                                                computeRevisionStatus(
                                                    law.filename,
                                                    laws.filter { it.lawNum == law.lawNum }
                                                        .map { it.filename },
                                                ),
                                            )
                                        }
                                    }
                                }
                                if (draft.isNotBlank() && suggestions.isEmpty()) {
                                    Text(
                                        "ライブラリに無い法令は、開くときに e-Gov から取得します。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ElawsMuted,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    item {
                        TextButton(onClick = {
                            groups = groups + EditGroup(
                                key = "new-${System.currentTimeMillis()}-${groups.size}",
                                title = "新しいグループ",
                                items = emptyList(),
                            )
                        }) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("グループを追加")
                        }
                    }

                    if (!set.readOnly) {
                        item {
                            HorizontalDivider()
                            TextButton(onClick = { confirmDelete = true }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ElawsDanger)
                                Spacer(Modifier.width(6.dp))
                                Text("セットを削除", color = ElawsDanger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("セットを削除") },
            text = { Text("「${set.name}」を削除します。法令そのものはライブラリに残ります。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("削除", color = ElawsDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
}
