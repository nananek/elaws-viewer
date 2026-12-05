package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw

/** Web の normalizeLawTitle と同じ規則。括弧書きと空白を落として照合する。 */
fun normalizeLawTitle(title: String): String =
    title.replace(Regex("（[^）]*）"), "").replace(Regex("[\\s\\u3000]"), "")

fun findDownloadedLaw(laws: List<DownloadedLaw>, title: String): DownloadedLaw? {
    val needle = normalizeLawTitle(title)
    return laws.firstOrNull { normalizeLawTitle(it.lawTitle) == needle }
}
