package jp.nananek.elaws.util

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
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
    val gothic: Boolean = false,
    val bold: Boolean = false,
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
                val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                if (spec.gothic) {
                    builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
                }
                if (spec.bold) {
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
                }
                if (spec.muted) {
                    builder.setSpan(ForegroundColorSpan(ElawsMuted.toArgb()), start, end, flags)
                }
                if (spec.isSentence) {
                    applyParentheticalStyles(builder, start, spec.text)
                }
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
                val children = node.children
                val caption = children.firstOrNull { it.kind == "articleCaption" }
                val title = children.firstOrNull { it.kind == "articleTitle" }
                val firstParagraph = children.firstOrNull { it.kind == "paragraph" }
                caption?.let {
                    appendBlock(
                        it.anchor, "articleCaption", 0f, 0f,
                        listOf(RunSpec(it.text, it.anchor, it.row)),
                    )
                }
                if (title != null) {
                    val specs = mutableListOf(
                        RunSpec(title.text, title.anchor, title.row, gothic = true, bold = true),
                    )
                    if (firstParagraph != null) {
                        var firstSentence = true
                        for (child in firstParagraph.children) {
                            if (child.kind == "sentence" || child.kind == "paragraphSentence") {
                                specs += RunSpec(
                                    child.text,
                                    child.anchor,
                                    child.row,
                                    isSentence = true,
                                    separatorBefore = firstSentence,
                                )
                                firstSentence = false
                            }
                        }
                    }
                    appendBlock(node.anchor, "articleLine", 0f, 1f, specs, 0)
                    if (firstParagraph != null) {
                        anchorOffsets.putIfAbsent(
                            firstParagraph.anchor,
                            anchorOffsets[title.anchor] ?: builder.length,
                        )
                        firstParagraph.children
                            .filter { it.kind == "item" }
                            .forEach { walk(it, depth) }
                    }
                } else if (firstParagraph != null) {
                    buildParagraph(firstParagraph, depth, ::appendBlock, ::walk, anchorOffsets)
                }
                for (child in children) {
                    when (child.kind) {
                        "articleCaption", "articleTitle" -> Unit
                        "paragraph" -> if (child !== firstParagraph) {
                            buildParagraph(child, depth, ::appendBlock, ::walk, anchorOffsets)
                        }
                        else -> walk(child, depth)
                    }
                }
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
            "paragraphNum", "sentence", "paragraphSentence", "itemTitle", "itemSentence", "itemColumn" -> {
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

/**
 * e-Gov の HTML と同じ段落番号。XML に ParagraphNum がある場合はその表記
 * （例: ２）をそのまま使い、無い場合（憲法など）は第2項以降に丸数字を補う。
 * 第1項は条文番号と同じ行なので番号を付けない。
 */
private fun paragraphNumberText(node: LawNode): String? {
    val num = node.children.firstOrNull { it.kind == "paragraphNum" }
    if (!num?.text.isNullOrBlank()) return num.text
    val ordinal = Regex("""/項(\d+)""").find(node.anchor)
        ?.groupValues?.get(1)?.toIntOrNull() ?: 1
    return if (ordinal > 1) circledNumber(ordinal) else null
}

private fun buildParagraph(
    node: LawNode,
    depth: Int,
    appendBlock: (String, String, Float, Float, List<RunSpec>, Int) -> Unit,
    walk: (LawNode, Int) -> Unit,
    anchorOffsets: MutableMap<String, Int>,
) {
    anchorOffsets.putIfAbsent(node.anchor, 0)
    val paragraphNum = node.children.firstOrNull { it.kind == "paragraphNum" }
    val number = paragraphNumberText(node)
    val lead = mutableListOf<RunSpec>()
    val items = mutableListOf<LawNode>()
    var sentenceSeen = false
    if (number != null) {
        lead += RunSpec(
            number,
            paragraphNum?.anchor ?: node.anchor,
            paragraphNum?.row ?: node.row,
            gothic = true,
            bold = true,
        )
    }
    for (child in node.children) {
        when (child.kind) {
            "paragraphNum" -> Unit
            "sentence", "paragraphSentence" -> {
                lead += RunSpec(
                    child.text,
                    child.anchor,
                    child.row,
                    isSentence = true,
                    separatorBefore = number != null && !sentenceSeen,
                )
                sentenceSeen = true
            }
            "item" -> items += child
        }
    }
    // e-Gov の margin-left: 1em; text-indent: -1em; に合わせたぶら下げ。
    appendBlock(node.anchor, "paragraph", 0f, 1f, lead, 0)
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
    var bodyStarted = false
    for (child in node.children) {
        when (child.kind) {
            "item" -> nested += child
            "itemTitle" -> own += RunSpec(
                child.text,
                child.anchor,
                child.row,
                gothic = true,
                bold = true,
            )
            // Column 由来の語句（「会社」「株式会社…」）は全角スペースで区切る。
            "itemColumn" -> {
                own += RunSpec(
                    child.text,
                    child.anchor,
                    child.row,
                    isSentence = true,
                    separatorBefore = true,
                )
                bodyStarted = true
            }
            // 同じ号の複数文は連続した地の文なので区切らない。
            // ただし号番号の直後の1文だけは全角スペースを置く。
            "itemSentence", "sentence" -> {
                own += RunSpec(
                    child.text,
                    child.anchor,
                    child.row,
                    isSentence = true,
                    separatorBefore = !bodyStarted,
                )
                bodyStarted = true
            }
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
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.8f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "part" -> {
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.35f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "chapter" -> {
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.2f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "section" -> {
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.08f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "subsection", "division", "articleTitle" -> {
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.04f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "preamble" -> {
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(RelativeSizeSpan(1.2f), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "articleCaption" -> {
            // 六法の条文見出しはゴシック体で示す。e-Gov と同じく太字。
            builder.setSpan(TypefaceSpan("sans-serif"), start, end, flags)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
        }
        "enactStatement" -> {
            builder.setSpan(RelativeSizeSpan(0.9f), start, end, flags)
            builder.setSpan(ForegroundColorSpan(ElawsMuted.toArgb()), start, end, flags)
        }
    }
}

/**
 * 本文中の（…）をゴシック・グレー・少し小さめにする。e-Gov の HTML と同じ
 * 見え方だが、行構造と選択範囲には影響しないよう同一 run 内の span で処理する。
 */
private fun applyParentheticalStyles(
    builder: SpannableStringBuilder,
    start: Int,
    text: String,
) {
    var depth = 0
    var segmentStart = -1
    val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    for (i in text.indices) {
        when (text[i]) {
            '（' -> {
                if (depth == 0) segmentStart = i
                depth++
            }
            '）' -> {
                if (depth > 0) {
                    depth--
                    if (depth == 0 && segmentStart >= 0) {
                        val s = start + segmentStart
                        val e = start + i + 1
                        builder.setSpan(TypefaceSpan("sans-serif"), s, e, flags)
                        builder.setSpan(ForegroundColorSpan(ElawsMuted.toArgb()), s, e, flags)
                        builder.setSpan(RelativeSizeSpan(0.9f), s, e, flags)
                        segmentStart = -1
                    }
                }
            }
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
