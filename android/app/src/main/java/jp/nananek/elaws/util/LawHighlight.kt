package jp.nananek.elaws.util

import android.graphics.Color
import android.text.Spanned
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import androidx.compose.ui.graphics.toArgb
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.theme.HighlightKind
import jp.nananek.elaws.ui.theme.styleFor

/**
 * 保存済みハイライトの位置を、現在の本文テキスト上の範囲へ解決する。
 *
 * 既存データには旧パーサのアンカー（`文main` / `文proviso` / `項N/頭` /
 * `欄N/文M` など）が残っているため、現在のアンカーへ読み替えたうえで
 * `startString` を検索する。アンカーだけで位置を決めると、文が分割された
 * 条文で数文字ずれることがある。
 */
fun locateSelectionRange(build: LawTextBuild, selection: SelectionObject): TextRange? =
    locateSelectionRange(build.index, selection)

fun locateSelectionRange(index: LawTextIndex, selection: SelectionObject): TextRange? {
    if (selection.isDeleted) return null
    val startRange = resolveAnchorRange(index, selection.startAnchor, selection.startString)
        ?: return null
    val startText = index.text.substring(startRange.start, startRange.end)
    val startRelative = findStartRelative(startText, selection)
    if (startRelative < 0) return null
    val start = startRange.start + startRelative

    val sameAnchor = selection.endAnchor.isBlank() ||
        selection.endAnchor == selection.startAnchor
    val end = if (sameAnchor) {
        (start + selection.startString.length).coerceAtMost(index.text.length)
    } else {
        val endRange = resolveAnchorRange(index, selection.endAnchor, selection.endString)
        if (endRange == null) {
            (start + selection.startString.length).coerceAtMost(index.text.length)
        } else {
            val endText = index.text.substring(endRange.start, endRange.end)
            val endRelative = findEndRelative(endText, selection.endString)
            if (endRelative >= 0) {
                endRange.start + endRelative
            } else {
                endRange.end
            }
        }
    }
    if (end <= start) return null
    return TextRange(start, end.coerceAtMost(index.text.length))
}

fun applyHighlightSpans(
    build: LawTextBuild,
    selections: List<SelectionObject>,
    revealHidden: Boolean,
) {
    val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    for (selection in selections) {
        val style = styleFor(selection.style) ?: continue
        val range = locateSelectionRange(build.index, selection) ?: continue
        when (style.kind) {
            HighlightKind.Marker -> {
                if (selection.style == 104 && !revealHidden) {
                    build.text.setSpan(
                        BackgroundColorSpan(style.color.toArgb()),
                        range.start,
                        range.end,
                        flags,
                    )
                    build.text.setSpan(
                        ForegroundColorSpan(Color.TRANSPARENT),
                        range.start,
                        range.end,
                        flags,
                    )
                } else if (selection.style == 104) {
                    build.text.setSpan(
                        BackgroundColorSpan(style.color.copy(alpha = 0.5f).toArgb()),
                        range.start,
                        range.end,
                        flags,
                    )
                } else {
                    build.text.setSpan(
                        BackgroundColorSpan(style.color.toArgb()),
                        range.start,
                        range.end,
                        flags,
                    )
                }
            }
            HighlightKind.Underline -> {
                // Web と同じく下線のみ。下線色はハイライト色に合わせる。
                build.text.setSpan(
                    ColoredUnderlineSpan(style.color.toArgb()),
                    range.start,
                    range.end,
                    flags,
                )
            }
        }
    }
}

/** アンカーを現在の本文の範囲へ解決する。旧アンカーの読み替えも行う。 */
internal fun resolveAnchorRange(
    index: LawTextIndex,
    anchor: String,
    needle: String?,
): TextRange? {
    if (anchor.isBlank()) return null
    index.anchorRanges[anchor]?.let { return it }

    val candidates = linkedSetOf<String>()
    fun add(value: String) {
        if (value.isNotBlank()) candidates += value
    }

    if (anchor.startsWith("本/")) add(anchor.removePrefix("本/"))
    when {
        anchor.endsWith("/頭") -> {
            val parent = anchor.removeSuffix("/頭")
            add("$parent/番号")
            add(parent)
        }
        anchor.endsWith("/文main") -> {
            add(anchor.removeSuffix("/文main") + "/文1")
        }
        anchor.endsWith("/文proviso") -> {
            val parent = anchor.removeSuffix("/文proviso")
            for (i in 2..9) add("$parent/文$i")
            add(parent)
        }
        anchor.endsWith("/文") -> add(anchor + "1")
    }

    Regex("""^(.*)/欄(\d+)/文(\d+)$""").find(anchor)?.let { match ->
        val base = match.groupValues[1]
        val column = match.groupValues[2].toIntOrNull() ?: 1
        val sentence = match.groupValues[3].toIntOrNull() ?: 1
        add("$base/文$sentence")
        add("$base/文$column")
        for (i in 1..12) add("$base/文$i")
        add(base)
    }

    var parent = anchor
    while ('/' in parent) {
        parent = parent.substringBeforeLast('/')
        add(parent)
    }

    val ranges = candidates.mapNotNull { candidate ->
        index.anchorRanges[candidate]?.let { candidate to it }
    }
    if (ranges.isEmpty()) return null
    if (needle.isNullOrEmpty()) return ranges.first().second
    return (ranges.firstOrNull { (_, range) -> rangeContains(index, range, needle) }
        ?: ranges.first()).second
}

private fun rangeContains(index: LawTextIndex, range: TextRange, needle: String): Boolean {
    if (needle.isEmpty()) return true
    val text = index.text.substring(range.start, range.end)
    if (text.contains(needle)) return true
    // 改行や全角スペースを挟む選択範囲は完全一致しないことがある。
    val prefix = needle.take(minOf(needle.length, 8))
    return prefix.length >= 2 && text.contains(prefix)
}

private fun findStartRelative(text: String, selection: SelectionObject): Int {
    val needle = selection.startString
    if (needle.isEmpty()) return selection.startIndexInRow.coerceIn(0, text.length)

    val occurrence = selection.startStringOccurrenceIndex.coerceAtLeast(0)
    indexOfOccurrence(text, needle, occurrence)?.let { return it }

    // Web/iOS の startIndexInRow は開始要素内の文字位置。改行を挟まない
    // 選択なら、この値が最も正確。
    val hinted = selection.startIndexInRow
    if (hinted in 0..text.length) {
        val compareLength = minOf(needle.length, 8, text.length - hinted)
        if (compareLength > 0 && text.regionMatches(hinted, needle, 0, compareLength)) {
            return hinted
        }
    }

    // 範囲をまたぐ選択では startString 全体が1つの run に無い。先頭の
    // 一致する部分だけを使って開始位置を決める。
    for (length in minOf(needle.length, 24) downTo 2) {
        val index = text.indexOf(needle.substring(0, length))
        if (index >= 0) return index
    }

    return if (hinted in 0..text.length) hinted else -1
}

private fun findEndRelative(text: String, endString: String?): Int {
    val needle = endString?.trim().orEmpty()
    if (needle.isEmpty()) return -1
    for (candidate in listOf(
        needle,
        needle.takeLast(12),
        needle.takeLast(8),
        needle.takeLast(4),
    )) {
        if (candidate.isEmpty()) continue
        val index = text.lastIndexOf(candidate)
        if (index >= 0) return index + candidate.length
    }
    return -1
}

private fun indexOfOccurrence(text: String, needle: String, occurrence: Int): Int? {
    if (needle.isEmpty()) return null
    var from = 0
    var found = -1
    repeat(occurrence + 1) {
        found = text.indexOf(needle, from)
        if (found < 0) return null
        from = found + needle.length
    }
    return if (found >= 0) found else null
}

/** UnderlineSpan は文字色で下線を引くため、色付き下線用の span を使う。 */
private class ColoredUnderlineSpan(
    private val color: Int,
) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) {
        tp.isUnderlineText = true
        tp.underlineColor = color
        tp.underlineThickness = maxOf(1f, tp.textSize * 0.08f)
    }
}
