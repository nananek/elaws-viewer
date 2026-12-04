package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.TagEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TagsUiState(
    val loading: Boolean = true,
    val entities: List<TagEntity> = emptyList(),
    val error: String? = null,
    val message: String? = null,
)

class TagsViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TagsUiState())
    val state: StateFlow<TagsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val entities = repository.tags().tagEntities
                _state.update { it.copy(loading = false, entities = entities) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "タグを取得できませんでした") }
            }
        }
    }

    fun rename(tagNumber: Int, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            try {
                repository.updateTagTitle(tagNumber, title.trim())
                refresh()
                _state.update { it.copy(message = "タグ名を変更しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "タグ名を変更できませんでした") }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { TagsViewModel(repository) }
        }
    }
}
