package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.ElawsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val laws: List<DownloadedLaw> = emptyList(),
    val query: String = "",
    val error: String? = null,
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
                _state.update { it.copy(loading = false, laws = laws) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "法令一覧を取得できませんでした") }
            }
        }
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repository) }
        }
    }
}
