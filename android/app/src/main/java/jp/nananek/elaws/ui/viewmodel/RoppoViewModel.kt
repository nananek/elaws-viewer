package jp.nananek.elaws.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.BuiltinRoppoSetInput
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsException
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.Folder
import jp.nananek.elaws.data.RoppoCatalog
import jp.nananek.elaws.data.RoppoGroupInput
import jp.nananek.elaws.data.RoppoItem
import jp.nananek.elaws.data.RoppoGroup
import jp.nananek.elaws.data.RoppoSet
import jp.nananek.elaws.data.RoppoSetInput
import jp.nananek.elaws.util.findDownloadedLaw
import jp.nananek.elaws.util.findLatestDownloadedLaw
import jp.nananek.elaws.util.normalizeLawTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PrepareProgress(
    val done: Int,
    val total: Int,
)

data class RoppoUiState(
    val loading: Boolean = true,
    val sets: List<RoppoSet> = emptyList(),
    val selectedId: String = "",
    val laws: List<DownloadedLaw> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val preparing: PrepareProgress? = null,
    val busyTitle: String? = null,
) {
    val selectedSet: RoppoSet?
        get() = sets.firstOrNull { it.uuid == selectedId }
            ?: sets.firstOrNull { !it.readOnly }
            ?: sets.firstOrNull()
}

/**
 * 六法セットの読み込み、カスタムセットの移行、セット内法令の取得を担う。
 * 選択中のセットは Web の localStorage と同じく端末に保存する。
 */
class RoppoViewModel(
    private val repository: ElawsRepository,
    context: Context,
) : ViewModel() {
    private val catalog = RoppoCatalog(context)
    private val prefs = context.getSharedPreferences("elaws_roppo", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(RoppoUiState())
    val state: StateFlow<RoppoUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { bootstrap() }
    }

    private suspend fun bootstrap() {
        _state.update { it.copy(loading = true, error = null) }
        try {
            val serverSets = repository.ensureRoppoSets(catalog.builtin)
            val laws = repository.laws()
            val folders = repository.folders()
            val sets = withMySelect(serverSets, laws, folders)
            val selected = chooseSelected(sets)
            _state.value = RoppoUiState(
                loading = false,
                sets = sets,
                selectedId = selected,
                laws = laws,
                folders = folders,
            )
        } catch (e: Exception) {
            _state.update {
                it.copy(loading = false, error = e.message ?: "六法セットを読み込めませんでした")
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(error = null) }
            try {
                val serverSets = repository.roppoSets()
                val laws = repository.laws()
                val folders = repository.folders()
                val sets = withMySelect(serverSets, laws, folders)
                val selected = chooseSelected(sets)
                _state.update {
                    it.copy(
                        loading = false,
                        sets = sets,
                        selectedId = selected,
                        laws = laws,
                        folders = folders,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "更新できませんでした") }
            }
        }
    }

    fun selectSet(uuid: String) {
        prefs.edit().putString(KEY_SELECTED, uuid).apply()
        _state.update { it.copy(selectedId = uuid) }
    }

    fun createSet(name: String, onCreated: (RoppoSet) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val set = repository.createRoppoSet(name.trim().ifBlank { "新しい六法セット" })
                selectSet(set.uuid)
                reloadData()
                onCreated(set)
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "セットを作成できませんでした") }
            }
        }
    }

    fun saveSet(uuid: String, name: String, groups: List<RoppoGroupInput>, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repository.replaceRoppoSet(
                    uuid,
                    RoppoSetInput(name = name.trim().ifBlank { "無題のセット" }, groups = groups),
                )
                reloadData()
                onSaved()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "セットを保存できませんでした") }
            }
        }
    }

    fun deleteSet(uuid: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repository.deleteRoppoSet(uuid)
                val serverSets = repository.roppoSets()
                val sets = withMySelect(serverSets, _state.value.laws, _state.value.folders)
                val selected = chooseSelected(sets)
                prefs.edit().putString(KEY_SELECTED, selected).apply()
                _state.update { it.copy(sets = sets, selectedId = selected) }
                onDeleted()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "セットを削除できませんでした") }
            }
        }
    }

    /** セット内の未取得法令を e-Gov からまとめて取得する。 */
    fun prepareSet(set: RoppoSet) {
        if (_state.value.preparing != null) return
        viewModelScope.launch {
            val laws = _state.value.laws
            val missing = set.groups
                .flatMap { it.items }
                .filter { findDownloadedLaw(laws, it.lawTitle) == null }
            if (missing.isEmpty()) {
                _state.update { it.copy(message = "未取得の法令はありません") }
                return@launch
            }
            _state.update { it.copy(preparing = PrepareProgress(0, missing.size)) }
            var done = 0
            var failed = 0
            for (item in missing) {
                try {
                    val lawId = resolveLawId(item.lawTitle, item.lawId)
                    repository.downloadLaw(lawId)
                } catch (_: Exception) {
                    failed += 1
                }
                done += 1
                _state.update { it.copy(preparing = PrepareProgress(done, missing.size)) }
            }
            val updated = runCatching { repository.laws() }.getOrDefault(_state.value.laws)
            _state.update {
                it.copy(
                    laws = updated,
                    preparing = null,
                    message = if (failed == 0) {
                        "未取得の法令を取得しました"
                    } else {
                        "${missing.size - failed} 件を取得しました（${failed} 件は取得できませんでした）"
                    },
                )
            }
        }
    }

    /** セットの項目を開く。未取得なら e-Gov から取得してライブラリに追加する。 */
    fun openItem(
        title: String,
        lawId: String?,
        latest: Boolean = false,
        onOpen: (lawId: String, auto: Boolean) -> Unit,
    ) {
        if (_state.value.busyTitle != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyTitle = title) }
            try {
                if (lawId != null && !latest) {
                    val exact = _state.value.laws.firstOrNull { it.filename == lawId }
                    if (exact != null) {
                        onOpen(exact.filename, false)
                        return@launch
                    }
                }
                if (latest) {
                    val current = resolveCurrentRevision(title)
                    val downloaded = _state.value.laws.firstOrNull {
                        current != null && it.filename.contains(current.second)
                    }
                    if (current != null && downloaded != null) {
                        onOpen(downloaded.filename, true)
                        return@launch
                    }
                    if (current != null) {
                        val response = repository.downloadLaw(current.first, current.second)
                        reloadData()
                        onOpen(response.lawId, true)
                        return@launch
                    }
                }
                if (!latest) {
                    val downloaded = findDownloadedLaw(_state.value.laws, title)
                    if (downloaded != null) {
                        onOpen(downloaded.filename, false)
                        return@launch
                    }
                }
                val resolved = resolveLawId(title, lawId)
                val response = repository.downloadLaw(resolved)
                reloadData()
                onOpen(response.lawId, latest)
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を開けませんでした") }
            } finally {
                _state.update { it.copy(busyTitle = null) }
            }
        }
    }

    /** ライブラリに追加せず、本文だけ取得して開く。 */
    fun openTemporary(title: String, lawId: String, onOpen: (String, String) -> Unit) {
        if (_state.value.busyTitle != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyTitle = title) }
            try {
                val response = repository.downloadLaw(lawId, temporary = true)
                onOpen(response.lawId, response.lawTitle)
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を開けませんでした") }
            } finally {
                _state.update { it.copy(busyTitle = null) }
            }
        }
    }

    /** Resolve the base law id for a set item so its revision history can open. */
    fun resolveRevisionLawId(title: String, lawId: String?, onReady: (String?) -> Unit) {
        val known = lawId ?: findLatestDownloadedLaw(_state.value.laws, title)?.filename
        val base = known?.substringBefore('_')
        if (!base.isNullOrBlank()) {
            onReady(base)
            return
        }
        viewModelScope.launch {
            val hits = runCatching { repository.searchLaws(title) }.getOrDefault(emptyList())
            val needle = normalizeLawTitle(title)
            val exact = hits.firstOrNull {
                normalizeLawTitle(it.revision_info.law_title) == needle
            }
            onReady(exact?.law_info?.law_id)
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun createFolder(title: String, parentUuid: String?) {
        viewModelScope.launch {
            try {
                repository.createFolder(title.trim().ifBlank { "新規フォルダ" }, parentUuid)
                _state.update { it.copy(message = "フォルダを作成しました") }
                reloadData()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "フォルダを作成できませんでした") }
            }
        }
    }

    fun renameFolder(uuid: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            try {
                repository.renameFolder(uuid, title.trim())
                _state.update { it.copy(message = "フォルダ名を変更しました") }
                reloadData()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "フォルダ名を変更できませんでした") }
            }
        }
    }

    fun deleteFolder(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteFolder(uuid)
                _state.update { it.copy(message = "フォルダを削除しました") }
                reloadData()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "フォルダを削除できませんでした") }
            }
        }
    }

    fun moveLaw(filename: String, path: String) {
        viewModelScope.launch {
            try {
                repository.setLawFolder(filename, path)
                _state.update { it.copy(message = "法令を移動しました") }
                reloadData()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を移動できませんでした") }
            }
        }
    }

    fun deleteLaw(filename: String) {
        viewModelScope.launch {
            try {
                repository.deleteLaw(filename)
                _state.update { it.copy(message = "法令を一覧から削除しました") }
                reloadData()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を削除できませんでした") }
            }
        }
    }

    private suspend fun resolveCurrentRevision(title: String): Pair<String, String>? {
        val hits = repository.searchLaws(title)
        val needle = normalizeLawTitle(title)
        val exact = hits.firstOrNull {
            normalizeLawTitle(it.revision_info.law_title) == needle
        } ?: return null
        return exact.law_info.law_id to exact.revision_info.law_revision_id
    }

    private suspend fun resolveLawId(title: String, lawId: String?): String {
        if (!lawId.isNullOrBlank()) return lawId
        val hits = repository.searchLaws(title)
        val needle = normalizeLawTitle(title)
        val exact = hits.firstOrNull {
            normalizeLawTitle(it.revision_info.law_title) == needle
        }
        return exact?.law_info?.law_id
            ?: throw ElawsException("e-Gov に「$title」が見つかりませんでした")
    }

    private suspend fun reloadData() {
        val serverSets = runCatching { repository.roppoSets() }
            .getOrDefault(_state.value.sets.filter { it.uuid != MY_SELECT_ID })
        val laws = runCatching { repository.laws() }.getOrDefault(_state.value.laws)
        val folders = runCatching { repository.folders() }.getOrDefault(_state.value.folders)
        val sets = withMySelect(serverSets, laws, folders)
        val selected = chooseSelected(sets)
        _state.update {
            it.copy(sets = sets, laws = laws, folders = folders, selectedId = selected)
        }
    }

    private fun withMySelect(
        serverSets: List<RoppoSet>,
        laws: List<DownloadedLaw>,
        folders: List<Folder>,
    ): List<RoppoSet> {
        val visible = serverSets.filterNot {
            !it.readOnly && it.name == MY_SELECT_NAME
        }
        return listOf(buildMySelectSet(laws, folders)) + visible
    }

    private fun buildMySelectSet(laws: List<DownloadedLaw>, folders: List<Folder>): RoppoSet {
        val sortedFolders = folders.sortedWith(
            compareBy({ it.path }, { it.title }),
        )
        val knownPaths = sortedFolders.map { normalizeLibraryPath(it.path) }.toSet()
        val groups = sortedFolders.map { folder ->
            val path = normalizeLibraryPath(folder.path)
            RoppoGroup(
                uuid = folder.uuid,
                title = folder.title,
                order = folder.order,
                items = laws
                    .filter { normalizeLibraryPath(it.filepath) == path }
                    .sortedBy { it.lawTitle }
                    .mapIndexed { index, law ->
                        RoppoItem(
                            uuid = law.uuid,
                            lawTitle = law.lawTitle,
                            lawId = law.filename,
                            autoLatest = law.autoLatest,
                            order = index,
                        )
                    },
            )
        }.toMutableList()
        val uncategorized = laws
            .filter { normalizeLibraryPath(it.filepath) !in knownPaths }
            .sortedBy { it.lawTitle }
            .mapIndexed { index, law ->
                RoppoItem(
                    uuid = law.uuid,
                    lawTitle = law.lawTitle,
                    lawId = law.filename,
                    autoLatest = law.autoLatest,
                    order = index,
                )
            }
        if (uncategorized.isNotEmpty()) {
            groups += RoppoGroup(
                uuid = "my-select-uncategorized",
                title = "未分類",
                order = 9999,
                items = uncategorized,
            )
        }
        return RoppoSet(
            uuid = MY_SELECT_ID,
            slug = "my-select",
            name = MY_SELECT_NAME,
            builtin = false,
            readOnly = false,
            order = -1,
            groups = groups,
        )
    }

    private fun normalizeLibraryPath(path: String?): String {
        val trimmed = path.orEmpty().trim().trim('/')
        return if (trimmed.isEmpty()) "/" else "/$trimmed/"
    }

    private fun chooseSelected(sets: List<RoppoSet>): String {
        val saved = prefs.getString(KEY_SELECTED, "").orEmpty()
        return sets.firstOrNull { it.uuid == saved }?.uuid
            ?: sets.firstOrNull { it.uuid == MY_SELECT_ID }?.uuid
            ?: sets.firstOrNull { !it.readOnly }?.uuid
            ?: sets.firstOrNull()?.uuid
            ?: ""
    }

    companion object {
        const val MY_SELECT_ID = "my-select"
        const val MY_SELECT_NAME = "マイセレクト六法"
        private const val KEY_SELECTED = "selected_set_id"

        fun factory(repository: ElawsRepository, context: Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { RoppoViewModel(repository, context.applicationContext) }
            }
    }
}
