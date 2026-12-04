package jp.nananek.elaws.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import jp.nananek.elaws.data.LawBody
import jp.nananek.elaws.data.LawNode
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.HighlightKind
import jp.nananek.elaws.ui.theme.styleFor

data class LawLine(
    val anchor: String,
    val row: Int,
    val kind: String,
    val text: String,
    val depth: Int = 0,
    val level: Int = 0,
    val isSentence: Boolean = false,
)

data class TocEntry(
    val anchor: String,
    val title: String,
    val index: Int,
    val level: Int,
)

data class LawDocument(
    val lines: List<LawLine>,
    val toc: List<TocEntry>,
    val anchorIndex: Map<String, Int>,
)

fun buildLawDocument(body: LawBody): LawDocument {
    val lines = mutableListOf<LawLine>()
    val toc = mutableListOf<TocEntry>()
    val anchorIndex = mutableMapOf<String, Int>()

    fun emit(line: LawLine) {
        if (line.text.isBlank()) return
        anchorIndex.putIfAbsent(line.anchor, lines.size)
        lines += line
    }

    var pendingCaption: String? = null

    fun walk(node: LawNode, itemDepth: Int) {
        when (node.kind) {
            "lawTitle" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 0))
                toc += TocEntry(node.anchor, node.text, lines.lastIndex, 0)
            }
            "part" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 1))
                toc += TocEntry(node.anchor, node.text, lines.lastIndex, 1)
            }
            "chapter" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 2))
                toc += TocEntry(node.anchor, node.text, lines.lastIndex, 2)
            }
            "section" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 3))
                toc += TocEntry(node.anchor, node.text, lines.lastIndex, 3)
            }
            "subsection", "division" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 4))
                toc += TocEntry(node.anchor, node.text, lines.lastIndex, 4)
            }
            "preamble" -> {
                val text = node.text.ifBlank { "前文" }
                emit(LawLine(node.anchor, node.row, node.kind, text, itemDepth, 1))
                toc += TocEntry(node.anchor, text, lines.lastIndex, 1)
            }
            "articleCaption" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 5))
                pendingCaption = node.text
            }
            "articleTitle" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth, 5))
                val tocTitle = if (pendingCaption.isNullOrBlank()) {
                    node.text
                } else {
                    "${node.text}　$pendingCaption"
                }
                toc += TocEntry(node.anchor, tocTitle, lines.lastIndex, 5)
                pendingCaption = null
            }
            "paragraphNum" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth))
            }
            "sentence", "paragraphSentence" -> {
                emit(
                    LawLine(
                        node.anchor,
                        node.row,
                        node.kind,
                        node.text,
                        itemDepth,
                        isSentence = true,
                    ),
                )
            }
            "item" -> {
                val start = lines.size
                node.children.forEach { walk(it, itemDepth + 1) }
                if (lines.size > start) anchorIndex.putIfAbsent(node.anchor, start)
                return
            }
            "itemTitle" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth))
            }
            "itemSentence", "itemColumn" -> {
                emit(
                    LawLine(
                        node.anchor,
                        node.row,
                        node.kind,
                        node.text,
                        itemDepth,
                        isSentence = true,
                    ),
                )
            }
            "enactStatement" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth))
            }
            "text" -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth))
            }
            "article", "paragraph" -> {
                if (node.kind == "article") pendingCaption = null
                val start = lines.size
                node.children.forEach { walk(it, itemDepth) }
                if (lines.size > start) anchorIndex.putIfAbsent(node.anchor, start)
                return
            }
            else -> {
                emit(LawLine(node.anchor, node.row, node.kind, node.text, itemDepth))
            }
        }
        node.children.forEach { walk(it, itemDepth) }
    }

    body.nodes.forEach { walk(it, 0) }
    return LawDocument(lines = lines, toc = toc, anchorIndex = anchorIndex)
}

fun annotatedLine(
    line: LawLine,
    selections: List<SelectionObject>,
): AnnotatedString {
    val relevant = selections.filter {
        !it.isDeleted && it.startAnchor == line.anchor && it.startString.isNotBlank()
    }
    if (relevant.isEmpty()) return AnnotatedString(line.text)

    return buildAnnotatedString {
        append(line.text)
        for (selection in relevant) {
            val style = styleFor(selection.style) ?: continue
            val start = selectionStart(line.text, selection)
            if (start < 0) continue
            val end = (start + selection.startString.length).coerceAtMost(line.text.length)
            if (end <= start) continue
            when (style.kind) {
                HighlightKind.Marker -> addStyle(
                    SpanStyle(
                        background = style.color.copy(alpha = if (selection.style == 104) 0.75f else 0.62f),
                        color = ElawsInk,
                        fontWeight = if (selection.style == 104) FontWeight.Medium else null,
                    ),
                    start,
                    end,
                )
                HighlightKind.Underline -> addStyle(
                    SpanStyle(
                        background = style.color.copy(alpha = 0.18f),
                        textDecoration = TextDecoration.Underline,
                    ),
                    start,
                    end,
                )
            }
        }
    }
}

private fun selectionStart(text: String, selection: SelectionObject): Int {
    val hinted = selection.startIndexInRow
    if (hinted in 0..text.length) {
        val end = (hinted + selection.startString.length).coerceAtMost(text.length)
        if (hinted < end && text.substring(hinted, end) == selection.startString) return hinted
    }
    return indexOfOccurrence(text, selection.startString, selection.startStringOccurrenceIndex)
}

private fun indexOfOccurrence(text: String, needle: String, occurrence: Int): Int {
    if (needle.isEmpty()) return -1
    var from = 0
    var found = -1
    repeat(occurrence + 1) {
        found = text.indexOf(needle, from)
        if (found < 0) return -1
        from = found + needle.length
    }
    return found
}
