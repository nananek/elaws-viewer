package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw
import java.time.LocalDate

/** Web の normalizeLawTitle と同じ規則。括弧書きと空白を落として照合する。 */
fun normalizeLawTitle(title: String): String =
    title.replace(Regex("（[^）]*）"), "").replace(Regex("[\\s\\u3000]"), "")

fun findDownloadedLaw(laws: List<DownloadedLaw>, title: String): DownloadedLaw? {
    val needle = normalizeLawTitle(title)
    return laws.firstOrNull { normalizeLawTitle(it.lawTitle) == needle }
}

/** 公式セットは e-Gov の現行版を開くため、バッジも最新の施行済み版に合わせる。 */
fun findLatestDownloadedLaw(laws: List<DownloadedLaw>, title: String): DownloadedLaw? {
    val needle = normalizeLawTitle(title)
    val matches = laws.filter { normalizeLawTitle(it.lawTitle) == needle }
    if (matches.size <= 1) return matches.firstOrNull()
    val siblings = matches.map { it.filename }
    return matches.firstOrNull {
        computeRevisionStatus(it.filename, siblings) == RevisionStatus.Current
    } ?: matches.maxByOrNull {
        parseEnforcementDate(it.filename) ?: LocalDate.MIN
    }
}
