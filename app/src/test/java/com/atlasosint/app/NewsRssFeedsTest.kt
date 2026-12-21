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
    @Test
    fun acceptsOnlyOfficialDwChineseArticleUrls() {
        val feed = NewsRssFeed(
            url = "https://rss.dw.com/rdf/rss-chi-all",
            sourceName = "德国之声中文网",
            articleDomain = "dw.com"
        )

        assertTrue(feed.acceptsArticleLink("https://www.dw.com/zh/example/a-123456"))
        assertFalse(feed.acceptsArticleLink("https://www.dw.com/en/example/a-123456"))
        assertFalse(feed.acceptsArticleLink("https://www.dw.com.evil.example/zh/example/a-123456"))
        assertFalse(feed.acceptsArticleLink("http://www.dw.com/zh/example/a-123456"))
    }

    @Test
    fun registersAllVerifiedOfficialDwChineseFeeds() {
        val dwFeeds = NewsRssFeeds.all.filter { it.sourceName == "德国之声中文网" }

        assertEquals(
            setOf(
                "https://rss.dw.com/rdf/rss-chi-all",
                "https://rss.dw.com/rdf/rss-chi-press",
                "https://rss.dw.com/rdf/rss-chi-cul",
                "https://rss.dw.com/rdf/rss-chi-eco",
                "https://rss.dw.com/rdf/rss-chi-sci"
            ),
            dwFeeds.map { it.url }.toSet()
        )
        assertEquals(5, dwFeeds.size)
    }

    @Test
    fun identifiesDwChinesePublisherFromArticleUrl() {
        assertEquals(
            "德国之声中文网",
            NewsRssFeeds.sourceNameForArticleUrl("https://www.dw.com/zh/example/a-123456")
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://www.dw.com/en/example/a-123456")
        )
    }


    @Test
    fun acceptsReutersGoogleNewsFallbackOnlyWithReutersSourceAttribution() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "路透社（Google News RSS）" }
        val link = "https://news.google.com/rss/articles/CBMi-example?oc=5"
        assertTrue(feed.acceptsArticleLink(link, "https://www.reuters.com"))
        assertFalse(feed.acceptsArticleLink(link, "https://example.com"))
        assertFalse(feed.acceptsArticleLink("https://example.com/article", "https://www.reuters.com"))
        assertFalse(feed.acceptsArticleLink(link, "http://www.reuters.com"))
        assertEquals("Google News RSS（来源以条目署名为准）", NewsRssFeeds.sourceNameForArticleUrl(link))
    }

    @Test
    fun registersReutersGoogleNewsFallbackFeed() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "路透社（Google News RSS）" }
        assertEquals("https://news.google.com/rss/search?q=site%3Areuters.com&hl=en-US&gl=US&ceid=US%3Aen", feed.url)
    }


    @Test
    fun acceptsApGoogleNewsFallbackOnlyWithApSourceAttribution() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "美联社（Google News RSS）" }
        val link = "https://news.google.com/rss/articles/CBMi-ap-example?oc=5"
        assertTrue(feed.acceptsArticleLink(link, "https://apnews.com"))
        assertTrue(feed.acceptsArticleLink(link, "https://www.apnews.com"))
        assertFalse(feed.acceptsArticleLink(link, "https://example.com"))
        assertFalse(feed.acceptsArticleLink(link, "https://apnews.com.evil.example"))
        assertFalse(feed.acceptsArticleLink("https://example.com/article", "https://apnews.com"))
        assertFalse(feed.acceptsArticleLink(link, "http://apnews.com"))
        // A Google News article URL alone does not reveal its publisher; the RSS <source url> does.
        assertEquals("Google News RSS（来源以条目署名为准）", NewsRssFeeds.sourceNameForArticleUrl(link))
    }

    @Test
    fun registersApGoogleNewsFallbackFeed() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "美联社（Google News RSS）" }
        assertEquals("https://news.google.com/rss/search?q=site%3Aapnews.com&hl=en-US&gl=US&ceid=US%3Aen", feed.url)
    }


    @Test
    fun registersEveryOfficialCnaChineseRssFeedAndFocusTaiwanEnglishFeed() {
        val cnaFeeds = NewsRssFeeds.all.filter { it.sourceName == "中央社" }
        assertEquals(
            setOf(
                "https://feeds.feedburner.com/rsscna/politics",
                "https://feeds.feedburner.com/rsscna/intworld",
                "https://feeds.feedburner.com/rsscna/mainland",
                "https://feeds.feedburner.com/rsscna/finance",
                "https://feeds.feedburner.com/rsscna/technology",
                "https://feeds.feedburner.com/rsscna/lifehealth",
                "https://feeds.feedburner.com/rsscna/social",
                "https://feeds.feedburner.com/rsscna/local",
                "https://feeds.feedburner.com/rsscna/culture",
                "https://feeds.feedburner.com/rsscna/sport",
                "https://feeds.feedburner.com/rsscna/stars"
            ),
            cnaFeeds.map { it.url }.toSet()
        )
        assertEquals(11, cnaFeeds.size)

        val englishFeed = NewsRssFeeds.all.single {
            it.sourceName == "中央社（Focus Taiwan 英文）"
        }
        assertEquals("https://feeds.feedburner.com/rsscna/engnews", englishFeed.url)
    }

    @Test
    fun acceptsOnlyCnaOwnedChineseAndFocusTaiwanArticleUrls() {
        val cna = NewsRssFeeds.all.first { it.sourceName == "中央社" }
        assertTrue(cna.acceptsArticleLink("https://www.cna.com.tw/news/aipl/202612100170.aspx"))
        assertFalse(cna.acceptsArticleLink("https://www.cna.com.tw/list/aipl.aspx"))
        assertFalse(cna.acceptsArticleLink("https://www.cna.com.tw.evil.example/news/aipl/1.aspx"))
        assertFalse(cna.acceptsArticleLink("http://www.cna.com.tw/news/aipl/1.aspx"))

        val english = NewsRssFeeds.all.single {
            it.sourceName == "中央社（Focus Taiwan 英文）"
        }
        assertTrue(english.acceptsArticleLink("https://focustaiwan.tw/politics/202612100015"))
        assertFalse(english.acceptsArticleLink("https://focustaiwan.tw/"))
        assertFalse(english.acceptsArticleLink("https://focustaiwan.tw.evil.example/politics/1"))
        assertFalse(english.acceptsArticleLink("http://focustaiwan.tw/politics/1"))
    }

    @Test
    fun identifiesCnaPublishersFromOriginalArticleUrls() {
        assertEquals(
            "中央社",
            NewsRssFeeds.sourceNameForArticleUrl("https://www.cna.com.tw/news/aopl/202612100237.aspx")
        )
        assertEquals(
            "中央社（Focus Taiwan 英文）",
            NewsRssFeeds.sourceNameForArticleUrl("https://focustaiwan.tw/politics/202612100015")
        )
    }

    @Test
    fun registersLiveXinhuaNewsFeed() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "新华社" }
        assertEquals("https://rsshub.app/news/whxw", feed.url)
    }

    @Test
    fun canonicalizesAndValidatesXinhuaOriginalArticleLinks() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "新华社" }
        val httpLink = "http://www.news.cn/20261210/79db4af8935c49bc91caa3d0b0d696f2/c.html"
        val httpsLink = "https://www.news.cn/20261210/79db4af8935c49bc91caa3d0b0d696f2/c.html"

        assertEquals(httpsLink, feed.canonicalizeArticleLink(httpLink))
        assertTrue(feed.acceptsArticleLink(httpsLink))
        assertFalse(feed.acceptsArticleLink("https://www.news.cn/politics/index.htm"))
        assertFalse(feed.acceptsArticleLink("https://news.cn.evil.example/20261210/id/c.html"))
        assertFalse(feed.acceptsArticleLink("https://example.com/20261210/id/c.html"))
    }

    @Test
    fun identifiesXinhuaPublisherFromOriginalArticleUrl() {
        assertEquals(
            "新华社",
            NewsRssFeeds.sourceNameForArticleUrl(
                "https://www.news.cn/20261210/79db4af8935c49bc91caa3d0b0d696f2/c.html"
            )
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://news.cn.evil.example/20261210/id/c.html")
        )
    }

    @Test
    fun registersLiveCctvNewsRssHubFeed() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "央视新闻（RSSHub）" }
        assertEquals("https://rsshub.app/cctv/news", feed.url)
    }

    @Test
    fun acceptsOnlyCctvNewsOriginalArticleHosts() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "央视新闻（RSSHub）" }
        assertTrue(feed.acceptsArticleLink("https://news.cctv.com/2026/12/10/ARTIexample.shtml"))
        assertTrue(feed.acceptsArticleLink("https://news.cctv.com/news/example.shtml"))
        assertFalse(feed.acceptsArticleLink("https://news.cctv.com.evil.example/article"))
        assertFalse(feed.acceptsArticleLink("https://example.com/article"))
        assertFalse(feed.acceptsArticleLink("http://news.cctv.com/article"))
    }

    @Test
    fun identifiesCctvPublisherFromOriginalArticleUrl() {
        assertEquals(
            "央视新闻",
            NewsRssFeeds.sourceNameForArticleUrl("https://news.cctv.com/2026/12/10/ARTIexample.shtml")
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://news.cctv.com.evil.example/article")
        )
    }


    @Test
    fun registersAllKnownNewYorkTimesChineseRssEndpoints() {
        val feeds = NewsRssFeeds.all.filter { it.sourceName == "纽约时报中文网" }
        assertEquals(
            setOf(
                "https://cn.nytimes.com/rss/",
                "https://cn.nytimes.com/rss/zh-hant/",
                "https://cn.nytimes.com/rss.html",
                "https://feeds.feedburner.com/nytcn",
                "https://feedx.net/rss/nytimes.xml"
            ),
            feeds.map { it.url }.toSet()
        )
        assertEquals(5, feeds.size)
        // FeedX provides full bodies and is deliberately first so duplicate
        // official-feed entries do not replace richer article content.
        assertEquals("https://feedx.net/rss/nytimes.xml", feeds.first().url)
    }

    @Test
    fun acceptsOnlyOriginalNewYorkTimesChineseArticleUrls() {
        val feed = NewsRssFeeds.all.first { it.sourceName == "纽约时报中文网" }
        assertTrue(feed.acceptsArticleLink("https://cn.nytimes.com/china/20261221/example/"))
        assertTrue(feed.acceptsArticleLink("https://www.cn.nytimes.com/world/20261221/example/"))
        assertFalse(feed.acceptsArticleLink("https://cn.nytimes.com/"))
        assertFalse(feed.acceptsArticleLink("https://cn.nytimes.com/rss/"))
        assertFalse(feed.acceptsArticleLink("https://cn.nytimes.com.evil.example/china/20261221/example/"))
        assertFalse(feed.acceptsArticleLink("http://cn.nytimes.com/china/20261221/example/"))
    }

    @Test
    fun canonicalizesTrackingParametersAcrossNewYorkTimesChineseFeeds() {
        val feed = NewsRssFeeds.all.first { it.sourceName == "纽约时报中文网" }
        assertEquals(
            "https://cn.nytimes.com/usa/20261221/example/",
            feed.canonicalizeArticleLink(
                "https://cn.nytimes.com/usa/20261221/example/?utm_source=RSS"
            )
        )
        assertEquals(
            "https://cn.nytimes.com/usa/20261221/example/",
            feed.canonicalizeArticleLink(
                "https://cn.nytimes.com/usa/20261221/example/"
            )
        )
    }

    @Test
    fun identifiesNewYorkTimesChinesePublisherFromOriginalArticleUrls() {
        assertEquals(
            "纽约时报中文网",
            NewsRssFeeds.sourceNameForArticleUrl("https://cn.nytimes.com/china/20261221/example/")
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://cn.nytimes.com/rss/")
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl("https://cn.nytimes.com.evil.example/china/20261221/example/")
        )
    }

}
