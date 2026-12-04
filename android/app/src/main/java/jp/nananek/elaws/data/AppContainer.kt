package jp.nananek.elaws.data

import android.content.Context

class AppContainer(context: Context) {
    private val sessionStore = SessionStore(context)
    val repository = ElawsRepository(sessionStore)
}
