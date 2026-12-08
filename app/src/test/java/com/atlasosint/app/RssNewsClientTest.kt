package com.atlasosint.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RssNewsClientTest {
    private val fixture = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0"><channel>
          <item>
            <title>Global climate report released</title>
            <link>https://www.bbc.com/news/world-123</link>
            <description><![CDATA[New global climate findings &amp; analysis.]]></description>
            <pubDate>Mon, 07 Dec 2026 09:00:00 GMT</pubDate>
          </item>
          <item>
            <title>Technology market update</title>
            <link>https://www.bbc.com/news/technology-456</link>
            <description>Technology companies report results.</description>
            <pubDate>Mon, 07 Dec 2026 08:00:00 GMT</pubDate>
          </item>
          <item>
            <title>Unsafe link must be skipped</title>
            <link>javascript:alert(1)</link>
          </item>
          <item>
            <title>Duplicate URL is ignored</title>
            <link>https://www.bbc.com/news/world-123</link>
          </item>
        </channel></rss>
    """.trimIndent()

    @Test
    fun parsesRssItemsNormalizesDatesAndDeduplicatesUrls() {
        val client = RssNewsClient()
        val articles = client.parseFeed(fixture)

        assertEquals(2, articles.size)
        assertEquals("Global climate report released", articles.first().title)
        assertEquals("2026-12-07T09:00:00Z", articles.first().publishedAt)
        assertEquals(64, articles.first().contentHash.length)
        assertTrue(articles.first().excerpt.contains("global climate"))
    }

    @Test
    fun filtersFeedItemsByKeywordAndKeepsProviderUrl() = runBlocking {
        val client = RssNewsClient(
            transport = RssHttpTransport { _, _, _ ->
                RssHttpResponse(200, "application/rss+xml; charset=utf-8", fixture)
            }
        )

        val results = client.search("technology")
        assertEquals(1, results.size)
        assertEquals("Technology market update", results.single().title)
        assertEquals("https://www.bbc.com/news/technology-456", results.single().url)
    }

    @Test
    fun multiWordSearchRequiresEveryTermAndRanksExactTitlePhraseFirst() = runBlocking {
        val rankedFixture = """
            <rss version="2.0"><channel>
              <item>
                <title>Policy debate continues after climate report</title>
                <link>https://www.bbc.com/news/policy-climate-1</link>
                <description>Officials discuss climate and policy developments.</description>
              </item>
              <item>
                <title>Climate policy update</title>
                <link>https://www.bbc.com/news/policy-climate-2</link>
                <description>New measures announced.</description>
              </item>
              <item>
                <title>Climate report released</title>
                <link>https://www.bbc.com/news/policy-climate-3</link>
                <description>New research on temperatures.</description>
              </item>
            </channel></rss>
        """.trimIndent()
        val client = RssNewsClient(
            transport = RssHttpTransport { _, _, _ ->
                RssHttpResponse(200, "application/rss+xml; charset=utf-8", rankedFixture)
            }
        )

        val results = client.search("climate policy")
        assertEquals(2, results.size)
        assertEquals("Climate policy update", results.first().title)
        assertTrue(results.all { it.title.contains("climate", ignoreCase = true) ||
            it.excerpt.contains("climate", ignoreCase = true) })
        assertTrue(results.all { it.title.contains("policy", ignoreCase = true) ||
            it.excerpt.contains("policy", ignoreCase = true) })
    }

    @Test
    fun defaultSearchUsesOnlyTheSelectedBbcProviderFeeds() = runBlocking {
        val requestedFeeds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val client = RssNewsClient(
            transport = RssHttpTransport { url, _, _ ->
                requestedFeeds += url.toString()
                RssHttpResponse(200, "application/rss+xml; charset=utf-8", fixture)
            }
        )

        val results = client.search("TECHNOLOGY companies")
        assertEquals(1, results.size)
        assertEquals("Technology market update", results.single().title)
        assertEquals(11, requestedFeeds.size)
        assertTrue(requestedFeeds.any { it.contains("/news/world/rss.xml") })
        assertTrue(requestedFeeds.any { it.contains("/news/technology/rss.xml") })
        assertTrue(requestedFeeds.any { it.contains("/news/politics/rss.xml") })
        assertTrue(requestedFeeds.any { it.contains("/news/world/asia/rss.xml") })
        assertTrue(requestedFeeds.all { it.contains("feeds.bbci.co.uk") })
        assertTrue(requestedFeeds.none { it.contains("rss.dw.com") || it.contains("aljazeera.com") || it.contains("euronews.com") })
    }

    @Test
    fun selectedProviderRequestsOnlyItsOwnFeeds() = runBlocking {
        val requestedFeeds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val client = RssNewsClient(
            transport = RssHttpTransport { url, _, _ ->
                requestedFeeds += url.toString()
                RssHttpResponse(200, "application/rss+xml; charset=utf-8", fixture)
            }
        )

        client.search("global", provider = RssNewsProvider.BBC)
        assertEquals(11, requestedFeeds.size)
        assertTrue(requestedFeeds.all { it.contains("feeds.bbci.co.uk") })

        requestedFeeds.clear()
        client.search("global", provider = RssNewsProvider.DEUTSCHE_WELLE)
        assertEquals(7, requestedFeeds.size)
        assertTrue(requestedFeeds.contains("https://rss.dw.com/rdf/rss-en-all"))
        assertTrue(requestedFeeds.contains("https://rss.dw.com/rdf/rss-en-world"))

        requestedFeeds.clear()
        client.search("global", provider = RssNewsProvider.AL_JAZEERA)
        assertEquals(listOf("https://www.aljazeera.com/xml/rss/all.xml"), requestedFeeds)

        requestedFeeds.clear()
        client.search("global", provider = RssNewsProvider.EURONEWS)
        assertEquals(7, requestedFeeds.size)
        assertTrue(requestedFeeds.all { it.startsWith("https://www.euronews.com/rss") })
    }

    @Test
    fun rejectsNonSuccessfulSelectedProviderResponses() = runBlocking {
        val client = RssNewsClient(
            transport = RssHttpTransport { _, _, _ ->
                RssHttpResponse(503, "text/plain", "unavailable")
            }
        )

        val error = runCatching { client.search("global", provider = RssNewsProvider.BBC) }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("HTTP 503"))
    }

    @Test
    fun rejectsOversizedFeedAndInvalidSearchInput() {
        val client = RssNewsClient()
        val oversized = "<rss>" + "x".repeat(512 * 1024) + "</rss>"
        val sizeError = runCatching { client.parseFeed(oversized) }.exceptionOrNull()
        val queryError = runCatching { runBlocking { client.search("x") } }.exceptionOrNull()

        assertTrue(sizeError?.message.orEmpty().contains("大小限制"))
        assertTrue(queryError is IllegalArgumentException)
    }
}
