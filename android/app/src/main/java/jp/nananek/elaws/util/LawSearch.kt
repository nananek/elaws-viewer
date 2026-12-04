package jp.nananek.elaws.util

data class LawSearchResult(
    val anchor: String,
    val index: Int,
    val title: String,
    val snippet: String,
)

fun searchLawLines(lines: List<LawLine>, query: String, limit: Int = 100): List<LawSearchResult> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    val results = mutableListOf<LawSearchResult>()
    for ((index, line) in lines.withIndex()) {
        if (!line.isSentence) continue
        val hit = line.text.indexOf(needle, ignoreCase = false)
        if (hit < 0) continue
        val start = (hit - 24).coerceAtLeast(0)
        val end = (hit + needle.length + 32).coerceAtMost(line.text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < line.text.length) "…" else ""
        results += LawSearchResult(
            anchor = line.anchor,
            index = index,
            title = anchorLabel(line.anchor),
            snippet = prefix + line.text.substring(start, end) + suffix,
        )
        if (results.size >= limit) break
    }
    return results
}

fun anchorLabel(anchor: String): String {
    val article = Regex("""条(\d+)(?:_(\d+))?""").find(anchor)
    val paragraph = Regex("""/項(\d+)""").find(anchor)
    val item = Regex("""/号(\d+)""").find(anchor)
    val parts = mutableListOf<String>()
    if (article != null) {
        val sub = article.groupValues[2]
        parts += if (sub.isNotEmpty()) "第${article.groupValues[1]}条の$sub" else "第${article.groupValues[1]}条"
    } else if (anchor.startsWith("前0")) {
        parts += "前文"
    }
    paragraph?.let { parts += "第${it.groupValues[1]}項" }
    item?.let { parts += "第${it.groupValues[1]}号" }
    return parts.joinToString(" ").ifBlank { anchor }
}
