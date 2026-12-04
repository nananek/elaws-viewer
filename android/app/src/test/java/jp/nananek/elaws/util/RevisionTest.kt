package jp.nananek.elaws.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RevisionTest {
    private val today = LocalDate.of(2024, 6, 1)

    @Test
    fun parsesEnforcementDateFromFilename() {
        assertEquals(LocalDate.of(2023, 4, 1), parseEnforcementDate("129AC0000000089_20230401_000000000"))
        assertNull(parseEnforcementDate("no-date-here"))
    }

    @Test
    fun currentWhenNoNewerEnforcedRevisionExists() {
        val status = computeRevisionStatus(
            "law_20230101_x",
            listOf("law_20230101_x", "law_20250101_y"),
            today,
        )
        assertEquals(RevisionStatus.Current, status)
    }

    @Test
    fun pastWhenNewerRevisionIsAlreadyEnforced() {
        val status = computeRevisionStatus(
            "law_20230101_x",
            listOf("law_20230101_x", "law_20240101_y"),
            today,
        )
        assertEquals(RevisionStatus.Past, status)
    }

    @Test
    fun futureWhenOwnDateIsAfterToday() {
        val status = computeRevisionStatus(
            "law_20250101_x",
            listOf("law_20250101_x", "law_20230101_y"),
            today,
        )
        assertEquals(RevisionStatus.Future, status)
    }
}
