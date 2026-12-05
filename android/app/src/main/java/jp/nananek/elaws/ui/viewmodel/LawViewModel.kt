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
import jp.nananek.elaws.data.PatchSelectionRequest
import jp.nananek.elaws.data.SelectionCreateRequest
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.data.Tag
import jp.nananek.elaws.data.TagEntity
import jp.nananek.elaws.util.LawDocument
import jp.nananek.elaws.util.LawSelectionRange
import jp.nananek.elaws.util.RevisionStatus
import jp.nananek.elaws.util.buildLawDocument
import jp.nananek.elaws.util.computeRevisionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LawUiState(
    val loading: Boolean = true,
    val body: LawBody? = null,
    val document: LawDocument? = null,
    val selections: List<SelectionObject> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val tagEntities: List<TagEntity> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val revisionStatus: RevisionStatus? = null,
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
                // 本文の構造化と補助データの取得を並行して進める。本文の
                // buildLawDocument は数MBの条文で重いので UI スレッドから外す。
                val loaded = coroutineScope {
                    val document = async(Dispatchers.Default) { buildLawDocument(body) }
                    val selections = async { repository.selections(lawId) }
                    val bookmarks = async { repository.bookmarks(body.lawNum) }
                    val tagsResponse = async { repository.tags(body.lawNum) }
                    val siblings = async {
                        repository.laws()
                            .filter { it.lawNum == body.lawNum }
                            .map { it.filename }
                    }
                    val documentValue = document.await()
                    val selectionsValue = selections.await()
                    val bookmarksValue = bookmarks.await()
                    val tagsValue = tagsResponse.await()
                    val siblingsValue = siblings.await()
                    LawUiState(
                        loading = false,
                        body = body,
                        document = documentValue,
                        selections = selectionsValue,
                        bookmarks = bookmarksValue,
                        tagEntities = tagsValue.tagEntities,
                        tags = tagsValue.tags.orEmpty(),
                        revisionStatus = if (siblingsValue.isNotEmpty()) {
                            computeRevisionStatus(body.lawId, siblingsValue)
                        } else {
                            null
                        },
                    )
                }
                _state.value = loaded
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "本文を取得できませんでした") }
            }
        }
    }

    fun createHighlight(range: LawSelectionRange, style: Int) {
        val body = _state.value.body ?: return
        viewModelScope.launch {
            try {
                repository.createSelection(
                    SelectionCreateRequest(
                        lawNo = body.lawNum,
                        style = style,
                        row = range.row,
                        startIndexInRow = range.startIndexInRow,
                        startAnchor = range.startAnchor,
                        endAnchor = range.endAnchor,
                        startString = range.startString,
                        startStringOccurrenceIndex = range.startStringOccurrenceIndex,
                        endString = range.endString,
                    ),
                )
                refreshSelections()
                _state.update { it.copy(message = "ハイライトを保存しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "ハイライトを保存できませんでした") }
            }
        }
    }

    fun updateSelectionStyle(uuid: String, style: Int) {
        viewModelScope.launch {
            try {
                repository.patchSelection(uuid, PatchSelectionRequest(style = style))
                refreshSelections()
                _state.update { it.copy(message = "色を変更しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "色を変更できませんでした") }
            }
        }
    }

    fun updateSelectionNotes(uuid: String, notes: String?) {
        viewModelScope.launch {
            try {
                repository.patchSelection(uuid, PatchSelectionRequest(notes = notes))
                refreshSelections()
                _state.update { it.copy(message = "メモを保存しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "メモを保存できませんでした") }
            }
        }
    }

    fun deleteSelection(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteSelection(uuid)
                refreshSelections()
                _state.update { it.copy(message = "ハイライトを削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "削除できませんでした") }
            }
        }
    }

    fun createBookmark(range: LawSelectionRange) {
        val body = _state.value.body ?: return
        viewModelScope.launch {
            try {
                repository.createBookmark(
                    BookmarkCreateRequest(
                        lawNo = body.lawNum,
                        anchor = range.startAnchor,
                        title = range.startString.take(80),
                        row = range.row,
                    ),
                )
                refreshBookmarks()
                _state.update { it.copy(message = "ブックマークを保存しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "ブックマークを保存できませんでした") }
            }
        }
    }

    fun deleteBookmark(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteBookmark(uuid)
                refreshBookmarks()
                _state.update { it.copy(message = "ブックマークを削除しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "削除できませんでした") }
            }
        }
    }

    fun applyTag(anchor: String, tagNumber: Int) {
        val body = _state.value.body ?: return
        viewModelScope.launch {
            try {
                repository.createTag(body.lawNum, anchor, tagNumber)
                refreshTags()
                _state.update { it.copy(message = "タグを付けました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "タグを付けられませんでした") }
            }
        }
    }

    fun removeTag(uuid: String) {
        viewModelScope.launch {
            try {
                repository.deleteTag(uuid)
                refreshTags()
                _state.update { it.copy(message = "タグを外しました") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "タグを外せませんでした") }
            }
        }
    }

    fun deleteLaw(onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.deleteLaw(lawId)
                onDeleted()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "法令を削除できませんでした") }
            }
        }
    }

    private suspend fun refreshSelections() {
        _state.update { it.copy(selections = repository.selections(lawId)) }
    }

    private suspend fun refreshBookmarks() {
        val body = _state.value.body ?: return
        _state.update { it.copy(bookmarks = repository.bookmarks(body.lawNum)) }
    }

    private suspend fun refreshTags() {
        val body = _state.value.body ?: return
        val response = repository.tags(body.lawNum)
        _state.update { it.copy(tagEntities = response.tagEntities, tags = response.tags.orEmpty()) }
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
