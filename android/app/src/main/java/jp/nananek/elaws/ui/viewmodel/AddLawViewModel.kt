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
    val loadingRevisions: Boolean = false,
    val results: List<EgovLawItem> = emptyList(),
    val revisionsFor: EgovLawItem? = null,
    val revisions: List<EgovLawItem> = emptyList(),
    val downloadedLawId: String? = null,
    val downloadedAutoLatest: Boolean = false,
    val error: String? = null,
)

class AddLawViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AddLawUiState())
    val state: StateFlow<AddLawUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value, error = null, revisionsFor = null, revisions = emptyList()) }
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

    fun showRevisions(item: EgovLawItem) {
        _state.update { it.copy(revisionsFor = item, loadingRevisions = true, revisions = emptyList(), error = null) }
        viewModelScope.launch {
            try {
                val key = item.law_info.law_num.ifBlank { item.law_info.law_id }
                val revisions = repository.lawRevisions(key)
                    .sortedByDescending { it.revision_info.amendment_enforcement_date.orEmpty() }
                _state.update { it.copy(loadingRevisions = false, revisions = revisions) }
            } catch (e: Exception) {
                _state.update { it.copy(loadingRevisions = false, error = e.message ?: "改正版を取得できませんでした") }
            }
        }
    }

    fun hideRevisions() {
        _state.update { it.copy(revisionsFor = null, revisions = emptyList()) }
    }

    fun download(item: EgovLawItem, revisionId: String? = null, autoLatest: Boolean? = null) {
        if (_state.value.downloading) return
        viewModelScope.launch {
            _state.update { it.copy(downloading = true, error = null) }
            try {
                val response = repository.downloadLaw(
                    item.law_info.law_id,
                    revisionId,
                    autoLatest = autoLatest,
                )
                _state.update {
                    it.copy(
                        downloading = false,
                        downloadedLawId = response.lawId,
                        downloadedAutoLatest = autoLatest == true,
                        revisionsFor = null,
                        revisions = emptyList(),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(downloading = false, error = e.message ?: "ダウンロードできませんでした") }
            }
        }
    }

    fun clearDownloaded() {
        _state.update { it.copy(downloadedLawId = null, downloadedAutoLatest = false) }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { AddLawViewModel(repository) }
        }
    }
}
