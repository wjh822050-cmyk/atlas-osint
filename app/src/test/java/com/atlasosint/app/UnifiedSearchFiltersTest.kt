package com.atlasosint.app

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class UnifiedSearchFiltersTest {
    private fun result(id: String, source: String, region: String?, publishedAt: String? = null) =
        UnifiedSearchResult(
            id = id, title = id, url = "https://example.org/$id", sourceName = source,
            sourceType = UnifiedSearchSourceType.NEWS, region = region, publishedAt = publishedAt,
            sourceUpdatedAt = null, collectedAt = "2026-12-07T10:00:00Z", excerpt = null,
            contentHash = id, publisher = source
        )

    private val now = Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()

    @Test
    fun filtersBySourceAndRegionTogether() {
        val items = listOf(
            result("bbc", "BBC", null),
            result("bbc-us", "BBC", "US"),
            result("euronews", "Euronews", "EU")
        )
        val filtered = filterUnifiedSearchResults(
            items, sourceName = "BBC", region = "US",
            sourceType = UnifiedSearchSourceType.NEWS, nowMillis = now
        )
        assertEquals(listOf("bbc-us"), filtered.map { it.id })
    }

    @Test
    fun unknownRegionCanBeSelectedExplicitly() {
        val items = listOf(result("known", "BBC", "US"), result("unknown", "BBC", null))
        assertEquals(
            listOf("unknown"),
            filterUnifiedSearchResults(items, region = "未标注", nowMillis = now).map { it.id }
        )
    }

    @Test
    fun timeFilterUsesPublicationDates() {
        val items = listOf(
            result("recent", "BBC", null, "2026-12-07T08:00:00Z"),
            result("old", "BBC", null, "2026-11-01T08:00:00Z"),
            result("unknown-date", "Euronews", null)
        )
        assertEquals(
            listOf("recent"),
            filterUnifiedSearchResults(
                items, timeRange = UnifiedSearchTimeRange.LAST_24_HOURS, nowMillis = now
            ).map { it.id }
        )
    }

    @Test
    fun excludesFutureTimestampsFromRecentRanges() {
        val future = result("future", "BBC", null, "2026-12-08T08:00:00Z")
        assertEquals(
            emptyList<UnifiedSearchResult>(),
            filterUnifiedSearchResults(
                listOf(future), timeRange = UnifiedSearchTimeRange.LAST_7_DAYS, nowMillis = now
            )
        )
    }
}
