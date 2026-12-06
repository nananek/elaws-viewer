package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw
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
    fun mapsEgovRevisionStatus() {
        assertEquals(RevisionStatus.Current, revisionStatusFromEgov("CurrentEnforced"))
        assertEquals(RevisionStatus.Past, revisionStatusFromEgov("PreviousEnforced"))
        assertEquals(RevisionStatus.Future, revisionStatusFromEgov("UnEnforced"))
        assertEquals(RevisionStatus.Past, revisionStatusFromEgov("Repeal"))
        assertNull(revisionStatusFromEgov(null))
    }

    @Test
    fun latestDownloadedLawPrefersTheCurrentRevision() {
        val old = DownloadedLaw(
            uuid = "old",
            lawNum = "明治二十九年法律第八十九号",
            lawTitle = "民法",
            filename = "129AC0000000089_20240401_old",
        )
        val current = DownloadedLaw(
            uuid = "current",
            lawNum = "明治二十九年法律第八十九号",
            lawTitle = "民法",
            filename = "129AC0000000089_20250401_current",
        )
        assertEquals(current, findLatestDownloadedLaw(listOf(old, current), "民法"))
        assertEquals(current, findLatestDownloadedLaw(listOf(current, old), "民法"))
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
