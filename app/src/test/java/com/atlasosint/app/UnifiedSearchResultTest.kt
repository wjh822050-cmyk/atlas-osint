package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSearchResultTest {
    @Test
    fun mapsNewsArticleWithoutLosingPublisherUrlOrPublicationTime() {
        val article = RssNewsArticle(
            title = "Global climate report",
            url = "https://example.org/news/123",
            publishedAt = "2026-12-07T09:00:00Z",
            collectedAt = "2026-12-07T09:05:00Z",
            excerpt = "A short summary",
            contentHash = "abc123"
        )

        val result = article.toUnifiedSearchResult(RssNewsProvider.BBC)

        assertEquals("Global climate report", result.title)
        assertEquals(article.url, result.url)
        assertEquals("BBC", result.sourceName)
        assertEquals(UnifiedSearchSourceType.NEWS, result.sourceType)
        assertEquals(article.publishedAt, result.publishedAt)
        assertNull(result.sourceUpdatedAt)
        assertEquals(article.collectedAt, result.collectedAt)
        assertEquals(article.excerpt, result.excerpt)
        assertEquals("news:abc123", result.id)
        assertEquals("BBC", result.publisher)
    }

    @Test
    fun mapsGovernmentModifiedTimeSeparatelyFromPublicationTime() {
        val dataset = GovernmentDataset(
            title = "Public health statistics",
            url = "https://catalog.data.gov/dataset/public-health",
            publisher = "US Agency",
            modifiedAt = "2026-12-06T12:00:00Z",
            excerpt = "Dataset catalogue entry",
            collectedAt = "2026-12-07T09:05:00Z",
            contentHash = "def456"
        )

        val result = dataset.toUnifiedSearchResult()

        assertEquals(dataset.title, result.title)
        assertEquals(dataset.url, result.url)
        assertEquals("Data.gov", result.sourceName)
        assertEquals(UnifiedSearchSourceType.GOVERNMENT, result.sourceType)
        assertEquals("US", result.region)
        assertNull(result.publishedAt)
        assertEquals(dataset.modifiedAt, result.sourceUpdatedAt)
        assertEquals(dataset.publisher, result.publisher)
        assertEquals("government:def456", result.id)
    }

    @Test
    fun mapsKnownEuropeanAndUkRegionsAndLeavesUnknownSourcesUnclassified() {
        val base = GovernmentDataset(
            title = "Dataset",
            url = "https://example.org/dataset",
            publisher = null,
            modifiedAt = null,
            excerpt = null,
            collectedAt = "2026-12-07T09:05:00Z",
            contentHash = "hash"
        )

        assertEquals("EU", base.copy(sourceName = "data.europa.eu").toUnifiedSearchResult().region)
        assertEquals("UK", base.copy(sourceName = "data.gov.uk").toUnifiedSearchResult().region)
        assertNull(base.copy(sourceName = "Other catalogue").toUnifiedSearchResult().region)
        assertTrue(base.copy(sourceName = "Other catalogue").toUnifiedSearchResult().id.startsWith("government:"))
    }
}
