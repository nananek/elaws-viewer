package jp.nananek.elaws.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CircledNumberTest {
    @Test
    fun mapsFirstFiftyNumbers() {
        assertEquals("①", circledNumber(1))
        assertEquals("②", circledNumber(2))
        assertEquals("⑳", circledNumber(20))
        assertEquals("㉑", circledNumber(21))
        assertEquals("㉟", circledNumber(35))
        assertEquals("㊱", circledNumber(36))
        assertEquals("㊿", circledNumber(50))
    }

    @Test
    fun normalizesFullWidthDigits() {
        assertEquals("②", circledNumber("２"))
        assertEquals("⑪", circledNumber("１１"))
        assertEquals("①", circledNumber("1"))
    }

    @Test
    fun fallsBackForOutOfRangeOrNonNumeric() {
        assertEquals("(51)", circledNumber(51))
        assertEquals("二十", circledNumber("二十"))
    }
}
