package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GdeltNewsClientTest {
    @Test
    fun parsesArticleAndPreservesProviderProvenance() {
        val client = GdeltNewsClient(waitForRateLimit = {}, sleepBeforeRetry = {})
        val articles = client.parseArticles(
            """{"articles":[{"title":"Example headline","url":"https://news.example.org/story","seendate":"20261207T090000Z","domain":"news.example.org","language":"English","sourcecountry":"United States"}]}"""
        )

        assertEquals(1, articles.size)
        assertEquals("Example headline", articles.single().title)
        assertEquals("2026-12-07T09:00:00Z", articles.single().publishedAt)
        assertTrue(articles.single().excerpt.contains("language=English"))
        assertEquals(64, articles.single().contentHash.length)
    }

    @Test
    fun skipsUnsafeAndMalformedArticleUrls() {
        val client = GdeltNewsClient(waitForRateLimit = {}, sleepBeforeRetry = {})
        val articles = client.parseArticles(
            """{"articles":[{"title":"Unsafe","url":"javascript:alert(1)"},{"title":"Valid","url":"https://news.example.org/ok"}]}"""
        )

        assertEquals(1, articles.size)
        assertEquals("Valid", articles.single().title)
    }

    @Test
    fun emptyArticleListIsHandled() {
        val client = GdeltNewsClient(waitForRateLimit = {}, sleepBeforeRetry = {})
        assertTrue(client.parseArticles("""{"articles":[]}""").isEmpty())
    }
}
