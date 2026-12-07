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

}
