package jp.nananek.elaws.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import jp.nananek.elaws.ElawsApplication
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data object Loading : AuthUiState
    data class LoggedOut(val error: String? = null) : AuthUiState
    data class LoggedIn(val session: Session) : AuthUiState
}

class AppViewModel(
    val repository: ElawsRepository,
) : ViewModel() {
    private val _auth = MutableStateFlow<AuthUiState>(AuthUiState.Loading)
    val auth: StateFlow<AuthUiState> = _auth.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.readSession()
            if (saved == null) {
                _auth.value = AuthUiState.LoggedOut()
            } else {
                repository.adoptSession(saved)
                _auth.value = AuthUiState.Loading
                _auth.value = if (repository.checkSession()) {
                    AuthUiState.LoggedIn(saved)
                } else {
                    AuthUiState.LoggedOut()
                }
            }
        }
        viewModelScope.launch {
            repository.session.drop(1).collect { session ->
                if (session != null) {
                    _auth.value = AuthUiState.LoggedIn(session)
                } else if (_auth.value !is AuthUiState.LoggedOut) {
                    _auth.value = AuthUiState.LoggedOut()
                }
            }
        }
    }

    fun login(serverUrl: String, username: String, password: String) {
        _auth.value = AuthUiState.Loading
        viewModelScope.launch {
            try {
                val session = repository.login(serverUrl, username, password)
                _auth.value = AuthUiState.LoggedIn(session)
            } catch (e: Exception) {
                _auth.value = AuthUiState.LoggedOut(e.message ?: "ログインできませんでした")
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            _auth.value = AuthUiState.LoggedOut()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ElawsApplication
                AppViewModel(app.container.repository)
            }
        }
    }
}
