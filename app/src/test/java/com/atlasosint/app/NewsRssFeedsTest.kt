package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsRssFeedsTest {
    @Test
    fun acceptsOfficialBbcChineseArticleUrlsOnly() {
        val feed = NewsRssFeed(
            url = "https://feeds.bbci.co.uk/zhongwen/trad/rss.xml",
            sourceName = "BBC中文网",
            articleDomain = "bbc.com"
        )

        assertTrue(feed.acceptsArticleLink("https://www.bbc.com/zhongwen/articles/c1234567890/trad"))
        assertFalse(feed.acceptsArticleLink("https://www.bbc.com/news/articles/c1234567890"))
        assertFalse(feed.acceptsArticleLink("https://www.bbc.com.evil.example/zhongwen/articles/c1234567890/trad"))
        assertFalse(feed.acceptsArticleLink("http://www.bbc.com/zhongwen/articles/c1234567890/trad"))
    }

    @Test
    fun acceptsOnlyVoaChineseArticleUrlsForVoaFeeds() {
        val feed = NewsRssFeed(
            url = "https://www.voachinese.com/api/example",
            sourceName = "美国之音中文网",
            articleDomain = "voachinese.com"
        )

        assertTrue(feed.acceptsArticleLink("https://www.voachinese.com/a/example/123.html"))
        assertFalse(feed.acceptsArticleLink("https://example.com/a/example"))
    }

    @Test
    fun identifiesThePublisherFromTheArticleUrl() {
        assertEquals(
            "BBC中文网",
            NewsRssFeeds.sourceNameForArticleUrl("https://www.bbc.com/zhongwen/articles/c1234567890/trad")
        )
        assertEquals(
            "美国之音中文网",
            NewsRssFeeds.sourceNameForArticleUrl("https://www.voachinese.com/a/example/123.html")
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://example.com/article/1")
        )
    }
}
