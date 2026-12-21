package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReutersRssFeedsTest {
    @Test
    fun registersEveryDocumentedReutersSectionAsItsOwnFeed() {
        assertEquals(29, ReutersRssFeeds.all.size)
        assertEquals(29, ReutersRssFeeds.all.map { it.url }.toSet().size)
        assertTrue(ReutersRssFeeds.all.all {
            it.sourceName == "路透社（Google News RSS）" &&
                it.url.startsWith("https://news.google.com/rss/search?q=") &&
                it.url.contains("site%3Areuters.com")
        })
        val urls = ReutersRssFeeds.all.map { it.url }
        assertTrue(urls.any { it.contains("/world/europe") })
        assertTrue(urls.any { it.contains("/world/china") })
        assertTrue(urls.any { it.contains("/business/energy") })
        assertTrue(urls.any { it.contains("/business/aerospace-defense") })
        assertTrue(urls.any { it.contains("/legal") })
        assertTrue(urls.any { it.contains("/technology") })
        assertTrue(urls.any { it.contains("/fact-check") })
    }

    @Test
    fun eachReutersSectionRequiresReutersSourceAttribution() {
        val feed = ReutersRssFeeds.all.first()
        val googleNewsLink = "https://news.google.com/rss/articles/CBMi-example?oc=5"
        assertTrue(feed.acceptsArticleLink(googleNewsLink, "https://www.reuters.com"))
        assertTrue(feed.acceptsArticleLink(googleNewsLink, "https://reuters.com"))
        assertEquals(
            false,
            feed.acceptsArticleLink(googleNewsLink, "https://example.com")
        )
    }
}
