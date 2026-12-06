package jp.nananek.elaws.util

import java.time.LocalDate
import java.time.ZoneOffset

enum class RevisionStatus(val label: String) {
    Current("現行最新"),
    Past("過去法"),
    Future("未施行"),
}

fun parseEnforcementDate(filename: String): LocalDate? {
    val parts = filename.split('_')
    if (parts.size < 2) return null
    val compact = parts[1]
    if (!Regex("""\d{8}""").matches(compact)) return null
    return runCatching {
        LocalDate.of(
            compact.substring(0, 4).toInt(),
            compact.substring(4, 6).toInt(),
            compact.substring(6, 8).toInt(),
        )
    }.getOrNull()
}

fun revisionStatusFromEgov(status: String?): RevisionStatus? = when (status) {
    "CurrentEnforced" -> RevisionStatus.Current
    "PreviousEnforced" -> RevisionStatus.Past
    "UnEnforced" -> RevisionStatus.Future
    "Repeal" -> RevisionStatus.Past
    else -> null
}

fun computeRevisionStatus(
    targetFilename: String,
    siblings: List<String>,
    today: LocalDate = LocalDate.now(ZoneOffset.UTC),
): RevisionStatus {
    val mine = parseEnforcementDate(targetFilename) ?: return RevisionStatus.Current
    if (mine.isAfter(today)) return RevisionStatus.Future
    for (sibling in siblings) {
        if (sibling == targetFilename) continue
        val date = parseEnforcementDate(sibling) ?: continue
        if (date.isAfter(mine) && !date.isAfter(today)) return RevisionStatus.Past
    }
    return RevisionStatus.Current
}
