package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LawTitleTest {
    @Test
    fun normalizeDropsParentheticalsAndWhitespace() {
        assertEquals(
            "民法",
            normalizeLawTitle("民法（明治二十九年法律第八十九号）"),
        )
        assertEquals(
            "商法",
            normalizeLawTitle("商法（第３編第３章）"),
        )
        assertEquals("日本国憲法", normalizeLawTitle(" 日本国 憲法 "))
    }

    @Test
    fun findDownloadedLawUsesNormalizedTitles() {
        val laws = listOf(
            DownloadedLaw(
                uuid = "u1",
                lawNum = "明治二十九年法律第八十九号",
                lawTitle = "民法",
                filename = "minpo",
            ),
        )
        assertEquals("minpo", findDownloadedLaw(laws, "民法（明治二十九年法律第八十九号）")?.filename)
        assertNull(findDownloadedLaw(laws, "会社法"))
    }
}
