package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsRssFeedsTest {
    @Test
    fun allExternalNewsSourcesAreCleared() {
        assertTrue(NewsRssFeeds.all.isEmpty())
    }

    @Test
    fun sourceAttributionDoesNotRetainPublisherMappings() {
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://example.com/article")
        )
    }

    @Test
    fun genericFeedParserRejectsNonHttpsArticleLinks() {
        val feed = NewsRssFeed(
            url = "https://example.com/feed.xml",
            sourceName = "test"
        )
        assertTrue(feed.acceptsArticleLink("https://example.com/article"))
        assertTrue(!feed.acceptsArticleLink("http://example.com/article"))
    }
}
