package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GdeltNewsClientTest {

    @Test
    fun reportsRateLimitSeparatelyAndHonorsRetryAfter() = runBlocking {
        val delays = mutableListOf<Long>()
        var calls = 0
        val client = GdeltNewsClient(
            transport = GdeltHttpTransport { _, _, _ ->
                calls++
                GdeltHttpResponse(429, "application/json", "{}", "12")
            },
            waitForRateLimit = {},
            sleepBeforeRetry = { delays += it }
        )

        val error = runCatching { client.search("Reuters") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("HTTP 429"))
        assertEquals(listOf(12_000L), delays)
        assertEquals(2, calls)
    }

    @Test
    fun reportsProviderServerFailureSeparately() = runBlocking {
        var calls = 0
        val client = GdeltNewsClient(
            transport = GdeltHttpTransport { _, _, _ ->
                calls++
                GdeltHttpResponse(503, "application/json", "{}")
            },
            waitForRateLimit = {},
            sleepBeforeRetry = {}
        )

        val error = runCatching { client.search("Reuters") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("HTTP 503"))
        assertTrue(error?.message.orEmpty().contains("服务暂时故障"))
        assertEquals(2, calls)
    }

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
