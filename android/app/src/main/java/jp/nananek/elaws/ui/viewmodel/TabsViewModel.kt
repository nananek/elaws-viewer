package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.UserTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TabsUiState(
    val tabs: List<UserTab> = emptyList(),
)

/**
 * Web の `state/tabs.ts` と同じく、開いている法令タブをサーバーに永続化する。
 * 端末内の表示はメモリ上の StateFlow が担い、失敗時は現在の状態を維持する。
 */
class TabsViewModel(
    private val repository: ElawsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TabsUiState())
    val state: StateFlow<TabsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { repository.tabs() }.onSuccess { serverTabs ->
                // 取得前に開いたタブを取りこぼさないよう、サーバー側を優先してマージする。
                val local = _state.value.tabs
                val serverIds = serverTabs.mapTo(mutableSetOf()) { it.lawId }
                val merged = serverTabs + local.filterNot { it.lawId in serverIds }
                _state.value = TabsUiState(tabs = merged)
            }
        }
    }

    fun open(lawId: String, title: String) {
        val current = _state.value.tabs
        val existing = current.firstOrNull { it.lawId == lawId }
        if (existing != null) {
            if (existing.title == title) return
            val updated = current.map { if (it.lawId == lawId) it.copy(title = title) else it }
            _state.value = TabsUiState(updated)
            persist(updated)
            return
        }
        val next = current + UserTab(lawId = lawId, title = title)
        _state.value = TabsUiState(next)
        persist(next)
    }

    fun close(lawId: String) {
        val next = _state.value.tabs.filterNot { it.lawId == lawId }
        if (next.size == _state.value.tabs.size) return
        _state.value = TabsUiState(next)
        persist(next)
    }

    private fun persist(tabs: List<UserTab>) {
        viewModelScope.launch {
            runCatching { repository.putTabs(tabs) }
        }
    }

    companion object {
        fun factory(repository: ElawsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { TabsViewModel(repository) }
        }
    }
}
