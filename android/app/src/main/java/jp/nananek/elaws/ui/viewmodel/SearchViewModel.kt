package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.SearchHit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    val hits: List<SearchHit> = emptyList(),
    val error: String? = null,
)

class SearchViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value, error = null) }
        job?.cancel()
        val query = value.trim()
        if (query.length < 2) {
            _state.update { it.copy(hits = emptyList(), loading = false) }
            return
        }
        job = viewModelScope.launch {
            delay(260)
            _state.update { it.copy(loading = true) }
            try {
                val hits = repository.searchGlobal(query)
                _state.update { it.copy(loading = false, hits = hits) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "検索できませんでした") }
            }
        }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel(repository) }
        }
    }
}
