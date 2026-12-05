package jp.nananek.elaws.data

import android.content.Context

/** 最後に開いた法令。アプリを開き直したときの「前回の続き」に使う。 */
class RecentLawStore(context: Context) {
    data class RecentLaw(
        val lawId: String,
        val title: String,
    )

    private val prefs = context.getSharedPreferences("elaws_recent", Context.MODE_PRIVATE)

    fun load(): RecentLaw? {
        val lawId = prefs.getString(KEY_ID, null).orEmpty()
        val title = prefs.getString(KEY_TITLE, null).orEmpty()
        if (lawId.isBlank() || title.isBlank()) return null
        return RecentLaw(lawId, title)
    }

    fun save(lawId: String, title: String) {
        if (lawId.isBlank() || title.isBlank()) return
        prefs.edit()
            .putString(KEY_ID, lawId)
            .putString(KEY_TITLE, title)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ID = "law_id"
        const val KEY_TITLE = "law_title"
    }
}
