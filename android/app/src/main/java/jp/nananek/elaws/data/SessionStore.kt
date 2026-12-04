package jp.nananek.elaws.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "session")

data class Session(
    val serverUrl: String,
    val username: String,
    val token: String,
)

class SessionStore(private val context: Context) {
    private object Keys {
        val serverUrl = stringPreferencesKey("server_url")
        val username = stringPreferencesKey("username")
        val token = stringPreferencesKey("token")
    }

    val session: Flow<Session?> = context.sessionDataStore.data.map { prefs ->
        val serverUrl = prefs[Keys.serverUrl]
        val token = prefs[Keys.token]
        if (serverUrl.isNullOrBlank() || token.isNullOrBlank()) {
            null
        } else {
            Session(serverUrl, prefs[Keys.username].orEmpty(), token)
        }
    }

    suspend fun save(session: Session) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.serverUrl] = session.serverUrl
            prefs[Keys.username] = session.username
            prefs[Keys.token] = session.token
        }
    }

    suspend fun clear() {
        context.sessionDataStore.edit { it.clear() }
    }
}
