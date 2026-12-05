package jp.nananek.elaws.util

import jp.nananek.elaws.data.SelectionObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LawHighlightTest {
    private val mainSentence = "意思表示は、表意者がその真意ではないことを知ってしたときであっても、そのためにその効力を妨げられない。"
    private val proviso = "ただし、相手方がその意思表示が表意者の真意ではないことを知り、又は知ることができたときは、その意思表示は、無効とする。"
    private val itemFirstColumn = "子会社"
    private val itemSecondColumn = "その第三者に対する妨害の停止の請求"

    private val text = StringBuilder()
    private val ranges = mutableMapOf<String, TextRange>()

    private fun add(anchor: String, value: String): TextRange {
        val start = text.length
        text.append(value)
        val range = TextRange(start, text.length)
        ranges[anchor] = range
        return range
    }

    private fun union(anchor: String, vararg children: TextRange) {
        ranges[anchor] = TextRange(
            children.minOf { it.start },
            children.maxOf { it.end },
        )
    }

    private val index: LawTextIndex = run {
        val preamble = add("前0/項1/文1", "日本国民は、正当に選挙された国会における代表者を通じて行動する。")
        add("前0", "前文")
        union("前0/項1", preamble)

        text.append('\n')
        val caption = add("条1/見出し", "（意思表示）")
        text.append('\n')
        val title = add("条1/頭", "第一条")
        text.append('　')
        val main = add("条1/項1/文1", mainSentence)
        val second = add("条1/項1/文2", proviso)
        text.append('\n')
        val itemNumber = add("条1/項1/号1/番号", "一")
        text.append('　')
        val item1 = add("条1/項1/号1/文1", itemFirstColumn)
        text.append('　')
        val item2 = add("条1/項1/号1/文2", itemSecondColumn)
        union("条1/項1/号1", itemNumber, item1, item2)
        union("条1/項1", main, second, itemNumber, item1, item2)

        text.append('\n')
        val paragraph2Number = add("条1/項2/番号", "２")
        val paragraph2Body = add("条1/項2/文1", "前項の規定は、第三者に対しても適用する。")
        union("条1/項2", paragraph2Number, paragraph2Body)
        union("条1", caption, title, main, second, itemNumber, item1, item2, paragraph2Number, paragraph2Body)

        LawTextIndex(text.toString(), ranges.toMap())
    }

    private fun selection(
        startAnchor: String,
        startString: String,
        startIndex: Int = 0,
        endAnchor: String = startAnchor,
        endString: String? = null,
        occurrence: Int = 0,
    ) = SelectionObject(
        uuid = "u",
        lawNo = "テスト法律第一号",
        style = 0,
        row = 0,
        startIndexInRow = startIndex,
        startAnchor = startAnchor,
        endAnchor = endAnchor,
        startString = startString,
        startStringOccurrenceIndex = occurrence,
        endString = endString,
    )

    private fun rangeText(selection: SelectionObject): String {
        val range = locateSelectionRange(index, selection)
        assertNotNull("selection was not located: ${selection.startAnchor}", range)
        return index.text.substring(range!!.start, range.end)
    }

    @Test
    fun legacyParagraphHeadingAnchorMapsToCurrentNumber() {
        assertEquals(
            "２",
            rangeText(selection("条1/項2/頭", "２", endAnchor = "条1/項2/頭")),
        )
    }

    @Test
    fun legacyMainAndProvisoAnchorsMapToSplitSentences() {
        assertEquals(
            "意思表示",
            rangeText(selection("条1/項1/文main", "意思表示")),
        )
        assertEquals(
            "ただし",
            rangeText(selection("条1/項1/文proviso", "ただし")),
        )
        assertEquals(
            "国民",
            rangeText(selection("前0/項1/文", "国民")),
        )
    }

    @Test
    fun articleContainerAnchorFindsCaptionText() {
        assertEquals(
            "（意思表示）",
            rangeText(selection("条1", "（意思表示）")),
        )
    }

    @Test
    fun legacyColumnAnchorFindsTheRightItemColumn() {
        assertEquals(
            "妨害の停止",
            rangeText(selection("条1/項1/号1/欄2/文1", "妨害の停止")),
        )
    }

    @Test
    fun crossSentenceSelectionSpansBothSentences() {
        val text = rangeText(
            selection(
                startAnchor = "条1/項1/文1",
                startString = mainSentence + proviso,
                endAnchor = "条1/項1/文2",
                endString = "無効とする。",
            ),
        )
        assertEquals(mainSentence + proviso, text)
    }

    @Test
    fun bookPrefixSectionAnchorResolvesToCurrentAnchor() {
        val section = TextRange(0, 1)
        val legacy = LawTextIndex("x", mapOf("編2/章3/節2/款1" to section))
        val range = locateSelectionRange(
            legacy,
            selection("本/編2/章3/節2/款1", "x"),
        )
        assertEquals(TextRange(0, 1), range)
    }
}
