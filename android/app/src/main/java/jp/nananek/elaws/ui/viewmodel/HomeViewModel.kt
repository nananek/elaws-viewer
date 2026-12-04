package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.Folder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val laws: List<DownloadedLaw> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val query: String = "",
    val error: String? = null,
    val message: String? = null,
) {
    val filtered: List<DownloadedLaw>
        get() {
            val q = query.trim()
            if (q.isEmpty()) return laws
            return laws.filter { it.lawTitle.contains(q) || it.lawNum.contains(q) }
        }
}

class HomeViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val laws = repository.laws()
                val folders = repository.folders()
                _state.update { it.copy(loading = false, laws = laws, folders = folders) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "法令一覧を取得できませんでした") }
            }
        }
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
    }

    fun createFolder(title: String, parentUuid: String?) {
        viewModelScope.launch {
            try {
                repository.createFolder(title.ifBlank { "新規フォルダ" }, parentUuid)
                refreshData()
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
                refreshData()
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
                refreshData()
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
                refreshData()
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
                refreshData()
                _state.update { it.copy(message = "法令を一覧から削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を削除できませんでした") }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun refreshData() {
        val laws = repository.laws()
        val folders = repository.folders()
        _state.update { it.copy(laws = laws, folders = folders) }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repository) }
        }
    }
}
