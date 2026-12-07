package com.atlasosint.app

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class UnifiedSearchFiltersTest {
    private fun result(
        id: String,
        source: String,
        type: UnifiedSearchSourceType,
        region: String?,
        publishedAt: String? = null,
        sourceUpdatedAt: String? = null
    ) = UnifiedSearchResult(
        id = id,
        title = id,
        url = "https://example.org/$id",
        sourceName = source,
        sourceType = type,
        region = region,
        publishedAt = publishedAt,
        sourceUpdatedAt = sourceUpdatedAt,
        collectedAt = "2026-12-07T10:00:00Z",
        excerpt = null,
        contentHash = id,
        publisher = source
    )

    private val now = Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()

    @Test
    fun filtersBySourceRegionAndCategoryTogether() {
        val items = listOf(
            result("bbc", "BBC", UnifiedSearchSourceType.NEWS, null),
            result("us", "美国 Data.gov", UnifiedSearchSourceType.GOVERNMENT, "US"),
            result("uk", "英国 data.gov.uk", UnifiedSearchSourceType.GOVERNMENT, "UK")
        )

        val filtered = filterUnifiedSearchResults(
            items,
            sourceName = "美国 Data.gov",
            region = "US",
            sourceType = UnifiedSearchSourceType.GOVERNMENT,
            nowMillis = now
        )

        assertEquals(listOf("us"), filtered.map { it.id })
    }

    @Test
    fun unknownRegionCanBeSelectedExplicitly() {
        val items = listOf(
            result("known", "美国 Data.gov", UnifiedSearchSourceType.GOVERNMENT, "US"),
            result("unknown", "BBC", UnifiedSearchSourceType.NEWS, null)
        )

        assertEquals(
            listOf("unknown"),
            filterUnifiedSearchResults(items, region = "未标注", nowMillis = now).map { it.id }
        )
    }

    @Test
    fun timeFilterUsesNewsPublicationAndGovernmentCatalogueUpdateDates() {
        val items = listOf(
            result("recent-news", "BBC", UnifiedSearchSourceType.NEWS, null, publishedAt = "2026-12-07T08:00:00Z"),
            result("old-news", "BBC", UnifiedSearchSourceType.NEWS, null, publishedAt = "2026-11-01T08:00:00Z"),
            result("recent-catalogue", "美国 Data.gov", UnifiedSearchSourceType.GOVERNMENT, "US", sourceUpdatedAt = "2026-12-06T18:00:00Z"),
            result("unknown-date", "Euronews", UnifiedSearchSourceType.NEWS, null)
        )

        assertEquals(
            setOf("recent-news", "recent-catalogue"),
            filterUnifiedSearchResults(
                items,
                timeRange = UnifiedSearchTimeRange.LAST_24_HOURS,
                nowMillis = now
            ).map { it.id }.toSet()
        )
    }

    @Test
    fun excludesFutureTimestampsFromRecentRanges() {
        val future = result(
            "future",
            "BBC",
            UnifiedSearchSourceType.NEWS,
            null,
            publishedAt = "2026-12-08T08:00:00Z"
        )

        assertEquals(
            emptyList<UnifiedSearchResult>(),
            filterUnifiedSearchResults(
                listOf(future),
                timeRange = UnifiedSearchTimeRange.LAST_7_DAYS,
                nowMillis = now
            )
        )
    }
}
