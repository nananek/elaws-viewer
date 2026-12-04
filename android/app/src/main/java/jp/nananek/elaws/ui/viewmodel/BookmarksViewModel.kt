package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.Bookmark
import jp.nananek.elaws.data.ElawsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BookmarkGroup(
    val lawNo: String,
    val lawId: String?,
    val lawTitle: String,
    val bookmarks: List<Bookmark>,
)

data class BookmarksUiState(
    val loading: Boolean = true,
    val groups: List<BookmarkGroup> = emptyList(),
    val error: String? = null,
)

class BookmarksViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(BookmarksUiState())
    val state: StateFlow<BookmarksUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val bookmarks = repository.bookmarks()
                val laws = repository.laws()
                val byLawNo = laws.associateBy { it.lawNum }
                val groups = bookmarks.groupBy { it.lawNo }.map { (lawNo, items) ->
                    val law = byLawNo[lawNo]
                    BookmarkGroup(
                        lawNo = lawNo,
                        lawId = law?.filename,
                        lawTitle = law?.lawTitle ?: lawNo,
                        bookmarks = items.sortedBy { it.row },
                    )
                }.sortedBy { it.lawTitle }
                _state.value = BookmarksUiState(loading = false, groups = groups)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "ブックマークを取得できませんでした") }
            }
        }
    }

    fun delete(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteBookmark(uuid)
                refresh()
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "削除できませんでした") }
            }
        }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { BookmarksViewModel(repository) }
        }
    }
}
