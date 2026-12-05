package jp.nananek.elaws.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.text.Spannable
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import jp.nananek.elaws.data.LawBody
import jp.nananek.elaws.data.SelectionObject
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.util.LawSelectionAction
import jp.nananek.elaws.util.LawSelectionRange
import jp.nananek.elaws.util.LawTextBuild
import jp.nananek.elaws.util.TightBackgroundSpan
import jp.nananek.elaws.util.applyHighlightSpans
import jp.nananek.elaws.util.resolveAnchorRange
import jp.nananek.elaws.util.buildLawText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LawBodyView(context: Context) : FrameLayout(context) {
    private val scrollView = ScrollView(context)
    private val textView = TextView(context)
    private var build: LawTextBuild? = null
    private var renderKey: String? = null
    private val renderScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var renderJob: Job? = null
    private var flashSpan: TightBackgroundSpan? = null
    private var flashAnimator: ValueAnimator? = null

    var onSelectionAction: ((LawSelectionRange, LawSelectionAction) -> Unit)? = null
    var onRendered: (() -> Unit)? = null

    val isReady: Boolean get() = build != null

    init {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        scrollView.isFillViewport = true
        addView(
            scrollView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        scrollView.addView(textView)
        configure()
    }

    private fun configure() {
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        // CSS の line-height: 1.85 は「文字サイズの1.85倍」の行高。
        // Android の第2引数はフォント既定行高への倍率なので、そのまま 1.85 を
        // 渡すと約2.2倍になり行間が広がりすぎる。差分を追加して 1.85em に揃える。
        val metrics = textView.paint.fontMetrics
        val defaultLineHeight = metrics.descent - metrics.ascent + metrics.leading
        val targetLineHeight = textView.textSize * 1.85f
        textView.setLineSpacing(
            (targetLineHeight - defaultLineHeight).coerceAtLeast(0f),
            1f,
        )
        textView.includeFontPadding = false
        textView.setTextColor(ElawsInk.toArgb())
        textView.setBackgroundColor(ElawsBg.toArgb())
        textView.typeface = Typeface.SERIF
        // 下端はフローティングの条文ジャンプボタンに隠れないよう広めに取る。
        textView.setPadding(dp(20), dp(12), dp(20), dp(112))
        textView.setTextIsSelectable(true)
        textView.isFocusable = true
        textView.isFocusableInTouchMode = true
        textView.breakStrategy = android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY
        textView.hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        textView.setCustomSelectionActionModeCallback(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                menu?.add(Menu.NONE, MENU_HIGHLIGHT, 1, "ハイライト")
                menu?.add(Menu.NONE, MENU_BOOKMARK, 2, "ブックマーク")
                menu?.add(Menu.NONE, MENU_TAG, 3, "タグ")
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean = true

            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
                val action = when (item?.itemId) {
                    MENU_HIGHLIGHT -> LawSelectionAction.Highlight
                    MENU_BOOKMARK -> LawSelectionAction.Bookmark
                    MENU_TAG -> LawSelectionAction.Tag
                    else -> return false
                }
                val range = selectionRange() ?: return false
                onSelectionAction?.invoke(range, action)
                mode?.finish()
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode?) = Unit
        })
    }

    fun render(
        body: LawBody,
        selections: List<SelectionObject>,
        revealHidden: Boolean,
        density: Density,
    ) {
        val key = buildString {
            append(body.lawId)
            append('|').append(revealHidden)
            for (s in selections) {
                append('|').append(s.uuid).append(':').append(s.style)
                append(':').append(s.startAnchor).append(':').append(s.startIndexInRow)
                append(':').append(s.startString)
                append(':').append(s.startStringOccurrenceIndex)
                append(':').append(s.endAnchor)
                append(':').append(s.endString).append(':').append(s.isDeleted)
            }
        }
        if (key == renderKey) return
        renderKey = key
        renderJob?.cancel()
        renderJob = renderScope.launch {
            // 条文の整形とハイライト span の付与は数秒かかることがある。
            // メインスレッドで行うとローディング表示が止まって見えるため、
            // Default で組み立ててから TextView に渡す。
            val built = withContext(Dispatchers.Default) {
                buildLawText(body, density).also {
                    applyHighlightSpans(it, selections, revealHidden) { textView.layout }
                }
            }
            if (renderKey != key) return@launch
            build = built
            textView.text = built.text
            onRendered?.invoke()
        }
    }

    fun scrollToAnchor(anchor: String, center: Boolean = true) {
        val offsets = build?.anchorOffsets ?: return
        var current = anchor
        var offset: Int? = offsets[current]
        while (offset == null) {
            val parent = current.substringBeforeLast('/', missingDelimiterValue = "")
            if (parent.isEmpty() || parent == current) break
            current = parent
            offset = offsets[current]
        }
        val target = offset ?: return
        textView.post {
            val layout = textView.layout ?: return@post
            val line = layout.getLineForOffset(target)
            val top = layout.getLineTop(line) + textView.paddingTop
            val centered = if (center) top - scrollView.height / 3 else top
            scrollView.smoothScrollTo(0, centered.coerceAtLeast(0))
            flashRange(anchor)
        }
    }

    /** ジャンプ先が一瞬だけ色付いて戻る確認アニメーション。 */
    private fun flashRange(anchor: String) {
        val built = build ?: return
        val range = resolveAnchorRange(built.index, anchor, null) ?: return
        val layout = textView.layout ?: return
        val textLength = textView.text.length
        val startOffset = range.start.coerceIn(0, (textLength - 1).coerceAtLeast(0))
        val endOffset = (range.end - 1).coerceIn(startOffset, (textLength - 1).coerceAtLeast(startOffset))
        val firstLine = layout.getLineForOffset(startOffset)
        val cappedLastLine = minOf(layout.getLineForOffset(endOffset), firstLine + 2)
        val flashStart = layout.getLineStart(firstLine)
        val flashEnd = layout.getLineEnd(cappedLastLine)
        if (flashEnd <= flashStart) return
        val spannable = textView.text as? Spannable ?: return
        flashAnimator?.cancel()
        flashSpan?.let { spannable.removeSpan(it) }
        val base = ElawsAccent.toArgb()
        val red = Color.red(base)
        val green = Color.green(base)
        val blue = Color.blue(base)
        val peakAlpha = 70
        val span = TightBackgroundSpan(
            Color.argb(peakAlpha, red, green, blue),
        ) { textView.layout }
        flashSpan = span
        spannable.setSpan(span, flashStart, flashEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500
            addUpdateListener { anim ->
                val progress = (anim.animatedValue as Float).coerceIn(0f, 1f)
                val alpha = if (progress < 0.3f) {
                    peakAlpha
                } else {
                    (peakAlpha * (1f - (progress - 0.3f) / 0.7f)).toInt().coerceIn(0, peakAlpha)
                }
                span.color = Color.argb(alpha, red, green, blue)
                textView.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    spannable.removeSpan(span)
                    if (flashSpan === span) flashSpan = null
                    textView.invalidate()
                }
            })
        }
        flashAnimator = animator
        animator.start()
    }

    private fun selectionRange(): LawSelectionRange? {
        val built = build ?: return null
        val start = textView.selectionStart
        val end = textView.selectionEnd
        if (start < 0 || end <= start) return null
        val runs = built.runs
        val startRun = runs.firstOrNull { start in it.start until it.end }
            ?: runs.firstOrNull { it.start >= start }
            ?: return null
        val endRun = runs.firstOrNull { (end - 1) in it.start until it.end }
            ?: runs.lastOrNull { it.start < end }
            ?: startRun
        var selected = textView.text.subSequence(start, end).toString()
        // 選択が run 間の区切り（全角スペースや改行）から始まった場合は、
        // 先頭の区切りを落として run の文字列に揃える。
        var startIndex = start - startRun.start
        if (startIndex < 0) {
            val skip = -startIndex
            if (selected.length <= skip) return null
            selected = selected.substring(skip)
            startIndex = 0
        }
        if (selected.isBlank()) return null
        startIndex = startIndex.coerceIn(0, startRun.text.length)
        val sameAnchor = startRun.anchor == endRun.anchor
        val prefix = startRun.text.take(startIndex)
        val occurrence = if (sameAnchor) countOccurrences(prefix, selected) else 0
        return LawSelectionRange(
            startAnchor = startRun.anchor,
            endAnchor = endRun.anchor,
            row = startRun.row,
            startIndexInRow = startIndex,
            startString = selected,
            endString = if (!sameAnchor) selected.takeLast(12) else null,
            startStringOccurrenceIndex = occurrence,
        )
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        if (needle.isEmpty()) return 0
        var count = 0
        var from = 0
        while (true) {
            val idx = haystack.indexOf(needle, from)
            if (idx < 0) break
            count++
            from = idx + needle.length
        }
        return count
    }

    override fun onDetachedFromWindow() {
        flashAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MENU_HIGHLIGHT = 1
        private const val MENU_BOOKMARK = 2
        private const val MENU_TAG = 3
    }
}
