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
import jp.nananek.elaws.data.RoppoItemInput
import jp.nananek.elaws.data.RoppoSet
import jp.nananek.elaws.data.RoppoSetInput
import jp.nananek.elaws.util.findDownloadedLaw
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
            var sets = repository.ensureRoppoSets(catalog.builtin)
            if (sets.none { !it.readOnly }) {
                // Web と同じく、初回は現在のライブラリをカスタムセットへ移行する。
                val laws = repository.laws()
                val folders = repository.folders()
                val groups = LinkedHashMap<String, MutableList<RoppoItemInput>>()
                val folderTitleByPath = folders.associate { it.path to it.title }
                for (law in laws) {
                    val title = folderTitleByPath[law.filepath] ?: "未分類"
                    groups.getOrPut(title) { mutableListOf() }
                        .add(RoppoItemInput(law.lawTitle, law.filename))
                }
                val created = repository.createRoppoSet("マイセレクト六法")
                repository.replaceRoppoSet(
                    created.uuid,
                    RoppoSetInput(
                        name = "マイセレクト六法",
                        groups = groups.map { (title, items) -> RoppoGroupInput(title, items) },
                    ),
                )
                sets = repository.roppoSets()
            }
            val laws = repository.laws()
            val folders = repository.folders()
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
                val sets = repository.roppoSets()
                val laws = repository.laws()
                val folders = repository.folders()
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
                val sets = repository.roppoSets()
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
    fun openItem(title: String, lawId: String?, onOpen: (String) -> Unit) {
        if (_state.value.busyTitle != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyTitle = title) }
            try {
                val downloaded = findDownloadedLaw(_state.value.laws, title)
                if (downloaded != null) {
                    onOpen(downloaded.filename)
                    return@launch
                }
                val resolved = resolveLawId(title, lawId)
                val response = repository.downloadLaw(resolved)
                reloadData()
                onOpen(response.lawId)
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

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun createFolder(title: String, parentUuid: String?) {
        viewModelScope.launch {
            try {
                repository.createFolder(title.trim().ifBlank { "新規フォルダ" }, parentUuid)
                reloadData()
                _state.update { it.copy(message = "フォルダを作成しました") }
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
                reloadData()
                _state.update { it.copy(message = "フォルダ名を変更しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "フォルダ名を変更できませんでした") }
            }
        }
    }

    fun deleteFolder(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteFolder(uuid)
                reloadData()
                _state.update { it.copy(message = "フォルダを削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "フォルダを削除できませんでした") }
            }
        }
    }

    fun moveLaw(filename: String, path: String) {
        viewModelScope.launch {
            try {
                repository.setLawFolder(filename, path)
                reloadData()
                _state.update { it.copy(message = "法令を移動しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を移動できませんでした") }
            }
        }
    }

    fun deleteLaw(filename: String) {
        viewModelScope.launch {
            try {
                repository.deleteLaw(filename)
                reloadData()
                _state.update { it.copy(message = "法令を一覧から削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を削除できませんでした") }
            }
        }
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
        val sets = runCatching { repository.roppoSets() }.getOrDefault(_state.value.sets)
        val laws = runCatching { repository.laws() }.getOrDefault(_state.value.laws)
        val folders = runCatching { repository.folders() }.getOrDefault(_state.value.folders)
        val selected = chooseSelected(sets)
        _state.update {
            it.copy(sets = sets, laws = laws, folders = folders, selectedId = selected)
        }
    }

    private fun chooseSelected(sets: List<RoppoSet>): String {
        val saved = prefs.getString(KEY_SELECTED, "").orEmpty()
        return sets.firstOrNull { it.uuid == saved }?.uuid
            ?: sets.firstOrNull { !it.readOnly }?.uuid
            ?: sets.firstOrNull()?.uuid
            ?: ""
    }

    companion object {
        private const val KEY_SELECTED = "selected_set_id"

        fun factory(repository: ElawsRepository, context: Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { RoppoViewModel(repository, context.applicationContext) }
            }
    }
}
