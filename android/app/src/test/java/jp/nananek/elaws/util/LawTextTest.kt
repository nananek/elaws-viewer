package jp.nananek.elaws.util

import jp.nananek.elaws.data.LawBody
import jp.nananek.elaws.data.LawNode
import jp.nananek.elaws.data.SelectionObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LawTextTest {
    private val body = LawBody(
        lawId = "LAW1",
        lawNum = "テスト法律第一号",
        lawTitle = "テスト法",
        nodes = listOf(
            LawNode(
                anchor = "条1",
                row = 1,
                kind = "article",
                children = listOf(
                    LawNode("条1/頭", 1, "articleTitle", "第一条"),
                    LawNode(
                        anchor = "条1/項1",
                        row = 2,
                        kind = "paragraph",
                        children = listOf(
                            LawNode("条1/項1/文1", 2, "sentence", "善管注意義務を負う。"),
                        ),
                    ),
                ),
            ),
        ),
    )

    @Test
    fun flattenIncludesArticleAndSentence() {
        val document = buildLawDocument(body)
        assertTrue(document.lines.any { it.anchor == "条1/頭" && it.text == "第一条" })
        assertTrue(document.lines.any { it.anchor == "条1/項1/文1" && it.isSentence })
        assertEquals(0, document.anchorIndex["条1"])
        assertEquals(1, document.anchorIndex["条1/項1"])
        assertTrue(document.toc.any { it.title == "第一条" })
    }

    @Test
    fun selectionAddsMarkerSpan() {
        val line = buildLawDocument(body).lines.first { it.anchor == "条1/項1/文1" }
        val annotated = annotatedLine(
            line,
            listOf(
                SelectionObject(
                    uuid = "u",
                    lawNo = body.lawNum,
                    style = 0,
                    startIndexInRow = 0,
                    startAnchor = line.anchor,
                    endAnchor = line.anchor,
                    startString = "善管注意義務",
                ),
            ),
        )
        assertTrue(annotated.spanStyles.isNotEmpty())
    }

    @Test
    fun searchFindsSentenceAnchors() {
        val results = searchLawLines(buildLawDocument(body).lines, "注意")
        assertEquals(1, results.size)
        assertEquals("条1/項1/文1", results.first().anchor)
    }
}
