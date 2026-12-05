package jp.nananek.elaws.data

import android.content.Context
import kotlinx.serialization.Serializable

@Serializable
private data class CatalogFile(val sets: List<BuiltinRoppoSetInput> = emptyList())

/**
 * Official 六法 lists bundled with the app. The JSON asset is generated from
 * `shared/src/roppoSets.ts` so Web and Android seed the same exam-year lists.
 */
class RoppoCatalog(context: Context) {
    val builtin: List<BuiltinRoppoSetInput> by lazy {
        val raw = context.assets.open("roppo-sets.json").bufferedReader().use { it.readText() }
        ApiClient.json.decodeFromString<CatalogFile>(raw).sets
    }
}
