package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.EgovLawItem
import jp.nananek.elaws.data.ElawsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddLawUiState(
    val query: String = "",
    val loading: Boolean = false,
    val downloading: Boolean = false,
    val results: List<EgovLawItem> = emptyList(),
    val downloadedLawId: String? = null,
    val error: String? = null,
)

class AddLawViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AddLawUiState())
    val state: StateFlow<AddLawUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value, error = null) }
        searchJob?.cancel()
        val query = value.trim()
        if (query.length < 2) {
            _state.update { it.copy(results = emptyList(), loading = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320)
            _state.update { it.copy(loading = true, error = null) }
            try {
                val results = repository.searchLaws(query)
                _state.update { it.copy(loading = false, results = results) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "検索できませんでした") }
            }
        }
    }

    fun download(item: EgovLawItem) {
        if (_state.value.downloading) return
        viewModelScope.launch {
            _state.update { it.copy(downloading = true, error = null) }
            try {
                val response = repository.downloadLaw(item.law_info.law_id)
                _state.update { it.copy(downloading = false, downloadedLawId = response.lawId) }
            } catch (e: Exception) {
                _state.update { it.copy(downloading = false, error = e.message ?: "ダウンロードできませんでした") }
            }
        }
    }

    fun clearDownloaded() {
        _state.update { it.copy(downloadedLawId = null) }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { AddLawViewModel(repository) }
        }
    }
}
