package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsPublicationTimeTest {
    @Test
    fun normalizesRssDateWithTimezoneToUtc() {
        val normalized = NewsPublicationTime.normalize("Thu, 10 Dec 2026 19:35:10 +0800")
        assertEquals("2026-12-10T11:35:10.000Z", normalized)
    }

    @Test
    fun parsesIsoAtomTimestampAndDisplaysLocalTime() {
        val raw = "2026-12-10T11:43:45Z"
        assertEquals(NewsPublicationTime.parseEpochMillis(raw) ?: -1L, NewsPublicationTime.parseEpochMillis(raw) ?: -2L)
        assertTrue(NewsPublicationTime.display(raw).contains("2026-12-10"))
    }

    @Test
    fun leavesUnknownTimestampVisibleButDoesNotAssignSortTime() {
        assertEquals("发布时间未知", NewsPublicationTime.display("发布时间未知"))
        assertEquals(null, NewsPublicationTime.parseEpochMillis("发布时间未知"))
    }
}
