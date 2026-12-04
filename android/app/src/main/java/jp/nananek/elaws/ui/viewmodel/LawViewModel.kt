package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.Bookmark
import jp.nananek.elaws.data.BookmarkCreateRequest
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.LawBody
import jp.nananek.elaws.data.SelectionCreateRequest
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.util.LawDocument
import jp.nananek.elaws.util.LawLine
import jp.nananek.elaws.util.buildLawDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LawUiState(
    val loading: Boolean = true,
    val body: LawBody? = null,
    val document: LawDocument? = null,
    val selections: List<SelectionObject> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val error: String? = null,
    val message: String? = null,
)

class LawViewModel(
    private val repository: ElawsRepository,
    private val lawId: String,
) : ViewModel() {
    private val _state = MutableStateFlow(LawUiState())
    val state: StateFlow<LawUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val body = repository.lawBody(lawId)
                val selections = repository.selections(lawId)
                val bookmarks = repository.bookmarks(body.lawNum)
                _state.value = LawUiState(
                    loading = false,
                    body = body,
                    document = buildLawDocument(body),
                    selections = selections,
                    bookmarks = bookmarks,
                )
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "本文を取得できませんでした") }
            }
        }
    }

    fun createHighlight(line: LawLine, style: Int) {
        val body = _state.value.body ?: return
        if (!line.isSentence) return
        viewModelScope.launch {
            try {
                repository.createSelection(
                    SelectionCreateRequest(
                        lawNo = body.lawNum,
                        style = style,
                        row = line.row,
                        startIndexInRow = 0,
                        startAnchor = line.anchor,
                        endAnchor = line.anchor,
                        startString = line.text,
                        startStringOccurrenceIndex = 0,
                    ),
                )
                val selections = repository.selections(lawId)
                _state.update { it.copy(selections = selections, message = "ハイライトを保存しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "ハイライトを保存できませんでした") }
            }
        }
    }

    fun deleteSelection(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteSelection(uuid)
                val selections = repository.selections(lawId)
                _state.update { it.copy(selections = selections, message = "ハイライトを削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "削除できませんでした") }
            }
        }
    }

    fun createBookmark(line: LawLine) {
        val body = _state.value.body ?: return
        viewModelScope.launch {
            try {
                repository.createBookmark(
                    BookmarkCreateRequest(
                        lawNo = body.lawNum,
                        anchor = line.anchor,
                        title = line.text.take(80),
                        row = line.row,
                    ),
                )
                val bookmarks = repository.bookmarks(body.lawNum)
                _state.update { it.copy(bookmarks = bookmarks, message = "ブックマークを保存しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "ブックマークを保存できませんでした") }
            }
        }
    }

    fun deleteBookmark(uuid: String) {
        val body = _state.value.body ?: return
        viewModelScope.launch {
            try {
                repository.deleteBookmark(uuid)
                val bookmarks = repository.bookmarks(body.lawNum)
                _state.update { it.copy(bookmarks = bookmarks, message = "ブックマークを削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "削除できませんでした") }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        fun factory(repository: ElawsRepository, lawId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { LawViewModel(repository, lawId) }
            }
    }
}
