package jp.nananek.elaws.util

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import jp.nananek.elaws.data.LawBody
import jp.nananek.elaws.data.LawNode
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.HighlightKind
import jp.nananek.elaws.ui.theme.styleFor

data class LawRun(
    val start: Int,
    val end: Int,
    val anchor: String,
    val row: Int,
    val text: String,
    val isSentence: Boolean,
)

data class LawTextBuild(
    val text: SpannableStringBuilder,
    val runs: List<LawRun>,
    val anchorOffsets: Map<String, Int>,
)

private data class RunSpec(
    val text: String,
    val anchor: String,
    val row: Int,
    val isSentence: Boolean = false,
    val separatorBefore: Boolean = false,
    val muted: Boolean = false,
)

fun buildLawText(body: LawBody, density: Density): LawTextBuild {
    val builder = SpannableStringBuilder()
    val runs = mutableListOf<LawRun>()
    val anchorOffsets = mutableMapOf<String, Int>()

    fun em(value: Float): Int = with(density) { (16f * value).sp.toPx().toInt() }

    fun appendBlock(
        anchor: String,
        kind: String,
        firstLineEm: Float,
        restEm: Float,
        specs: List<RunSpec>,
        topBlankLines: Int = 0,
    ) {
        if (specs.isEmpty()) return
        repeat(topBlankLines) { builder.append('\n') }
        val blockStart = builder.length
        for (spec in specs) {
            if (builder.length > blockStart && spec.separatorBefore) builder.append('　')
            val start = builder.length
            builder.append(spec.text)
            val end = builder.length
            if (end > start) {
                runs += LawRun(start, end, spec.anchor, spec.row, spec.text, spec.isSentence)
                anchorOffsets.putIfAbsent(spec.anchor, start)
            }
        }
        val blockEnd = builder.length
        if (blockEnd <= blockStart) return
        anchorOffsets.putIfAbsent(anchor, blockStart)
        builder.setSpan(
            LeadingMarginSpan.Standard(em(firstLineEm), em(restEm)),
            blockStart,
            blockEnd,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        applyBlockStyle(builder, kind, blockStart, blockEnd)
        for (run in runs) {
            if (run.start < blockStart || run.start >= blockEnd) continue
            if (run.anchor.endsWith("/番号")) {
                builder.setSpan(
                    ForegroundColorSpan(ElawsMuted.toArgb()),
                    run.start,
                    run.end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        builder.append('\n')
    }

    fun walk(node: LawNode, depth: Int) {
        when (node.kind) {
            "lawTitle" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
                topBlankLines = if (builder.isEmpty()) 0 else 1,
            )
            "part" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
                topBlankLines = if (builder.isEmpty()) 0 else 1,
            )
            "chapter" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
                topBlankLines = if (builder.isEmpty()) 0 else 1,
            )
            "section" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
                topBlankLines = 1,
            )
            "subsection", "division" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
            )
            "article" -> {
                val start = builder.length
                node.children.forEach { walk(it, depth) }
                anchorOffsets.putIfAbsent(node.anchor, start)
            }
            "articleCaption" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
            )
            "articleTitle" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
                topBlankLines = 1,
            )
            "preamble" -> {
                anchorOffsets.putIfAbsent(node.anchor, builder.length)
                appendBlock(
                    node.anchor, "preamble", 0f, 0f,
                    listOf(RunSpec("前文", node.anchor, node.row)),
                )
                node.children.forEach { walk(it, depth) }
            }
            "paragraph" -> buildParagraph(node, depth, ::appendBlock, ::walk, anchorOffsets)
            "item" -> buildItem(node, depth, ::appendBlock, ::walk, anchorOffsets)
            "paragraphNum", "sentence", "paragraphSentence", "itemTitle", "itemSentence" -> {
                // These are handled by their parent paragraph/item.
            }
            "enactStatement" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row, muted = true)),
            )
            "text" -> appendBlock(
                node.anchor, node.kind, 0f, 0f,
                listOf(RunSpec(node.text, node.anchor, node.row)),
            )
            else -> {
                if (node.text.isNotBlank()) {
                    appendBlock(
                        node.anchor, node.kind, 0f, 0f,
                        listOf(RunSpec(node.text, node.anchor, node.row)),
                    )
                }
                node.children.forEach { walk(it, depth) }
            }
        }
    }

    body.nodes.forEach { walk(it, 0) }
    resolveContainerOffsets(body.nodes, runs, anchorOffsets)
    return LawTextBuild(builder, runs, anchorOffsets)
}

private fun resolveContainerOffsets(
    nodes: List<LawNode>,
    runs: List<LawRun>,
    offsets: MutableMap<String, Int>,
) {
    val runByAnchor = runs.associateBy { it.anchor }
    fun firstRun(node: LawNode): LawRun? {
        runByAnchor[node.anchor]?.let { return it }
        for (child in node.children) {
            firstRun(child)?.let { return it }
        }
        return null
    }
    fun walk(node: LawNode) {
        val first = firstRun(node)
        if (first != null) {
            val current = offsets[node.anchor]
            if (current == null || current == 0) offsets[node.anchor] = first.start
        }
        node.children.forEach { walk(it) }
    }
    nodes.forEach { walk(it) }
}

private fun buildParagraph(
    node: LawNode,
    depth: Int,
    appendBlock: (String, String, Float, Float, List<RunSpec>, Int) -> Unit,
    walk: (LawNode, Int) -> Unit,
    anchorOffsets: MutableMap<String, Int>,
) {
    anchorOffsets.putIfAbsent(node.anchor, 0)
    val numbered = node.children.any { it.kind == "paragraphNum" }
    val lead = mutableListOf<RunSpec>()
    val items = mutableListOf<LawNode>()
    var spaceBeforeNext = false
    for (child in node.children) {
        when (child.kind) {
            "paragraphNum" -> {
                lead += RunSpec(child.text, child.anchor, child.row, muted = true)
                spaceBeforeNext = true
            }
            "sentence", "paragraphSentence" -> {
                lead += RunSpec(
                    child.text,
                    child.anchor,
                    child.row,
                    isSentence = true,
                    separatorBefore = spaceBeforeNext,
                )
                spaceBeforeNext = false
            }
            "item" -> items += child
        }
    }
    if (lead.isNotEmpty()) {
        appendBlock(
            node.anchor,
            "paragraph",
            if (numbered) 0f else 1f,
            0f,
            lead,
            0,
        )
    }
    for (item in items) walk(item, depth)
}

private fun buildItem(
    node: LawNode,
    depth: Int,
    appendBlock: (String, String, Float, Float, List<RunSpec>, Int) -> Unit,
    walk: (LawNode, Int) -> Unit,
    anchorOffsets: MutableMap<String, Int>,
) {
    anchorOffsets.putIfAbsent(node.anchor, 0)
    val own = mutableListOf<RunSpec>()
    val nested = mutableListOf<LawNode>()
    for (child in node.children) {
        when (child.kind) {
            "item" -> nested += child
            "itemTitle" -> own += RunSpec(child.text, child.anchor, child.row, muted = true)
            "itemSentence", "sentence" -> own += RunSpec(
                child.text,
                child.anchor,
                child.row,
                isSentence = true,
                separatorBefore = own.isNotEmpty(),
            )
        }
    }
    if (own.isNotEmpty()) {
        appendBlock(
            node.anchor,
            "item",
            1f + depth,
            2f + depth,
            own,
            0,
        )
    }
    for (item in nested) walk(item, depth + 1)
}

private fun applyBlockStyle(
    builder: SpannableStringBuilder,
    kind: String,
    start: Int,
    end: Int,
) {
    val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    when (kind) {
        "lawTitle" -> {
            builder.setSpan(RelativeSizeSpan(1.8f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "part" -> {
            builder.setSpan(RelativeSizeSpan(1.35f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "chapter" -> {
            builder.setSpan(RelativeSizeSpan(1.2f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "section" -> {
            builder.setSpan(RelativeSizeSpan(1.08f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "subsection", "division", "articleTitle" -> {
            builder.setSpan(RelativeSizeSpan(1.04f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "preamble" -> {
            builder.setSpan(RelativeSizeSpan(1.2f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "articleCaption", "enactStatement" -> {
            builder.setSpan(RelativeSizeSpan(0.9f), start, end, flags)
            builder.setSpan(ForegroundColorSpan(ElawsMuted.toArgb()), start, end, flags)
        }
    }
}

fun applyHighlightSpans(
    build: LawTextBuild,
    selections: List<SelectionObject>,
    revealHidden: Boolean,
) {
    val runsByAnchor = build.runs.associateBy { it.anchor }
    val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    for (selection in selections) {
        if (selection.isDeleted) continue
        val style = styleFor(selection.style) ?: continue
        val startRun = runsByAnchor[selection.startAnchor] ?: continue
        val endRun = runsByAnchor[selection.endAnchor] ?: startRun
        var start = (startRun.start + selection.startIndexInRow).coerceIn(startRun.start, startRun.end)
        if (selection.startString.isNotEmpty()) {
            val hinted = startRun.text.indexOf(selection.startString)
            if (start == startRun.end || (hinted >= 0 && selection.startIndexInRow > startRun.text.length)) {
                start = if (hinted >= 0) startRun.start + hinted else start
            }
        }
        val end = if (selection.startAnchor == selection.endAnchor) {
            (start + selection.startString.length).coerceAtMost(startRun.end)
        } else {
            val endNeedle = selection.endString.orEmpty()
            val idx = if (endNeedle.isNotEmpty()) endRun.text.lastIndexOf(endNeedle) else -1
            if (idx >= 0) endRun.start + idx + endNeedle.length else endRun.end
        }
        if (end <= start) continue
        when (style.kind) {
            HighlightKind.Marker -> {
                build.text.setSpan(
                    BackgroundColorSpan(style.color.toArgb()),
                    start,
                    end,
                    flags,
                )
                if (selection.style == 104 && !revealHidden) {
                    build.text.setSpan(
                        ForegroundColorSpan(android.graphics.Color.TRANSPARENT),
                        start,
                        end,
                        flags,
                    )
                }
            }
            HighlightKind.Underline -> {
                build.text.setSpan(
                    BackgroundColorSpan(style.color.copy(alpha = 0.22f).toArgb()),
                    start,
                    end,
                    flags,
                )
                build.text.setSpan(UnderlineSpan(), start, end, flags)
            }
        }
    }
}
