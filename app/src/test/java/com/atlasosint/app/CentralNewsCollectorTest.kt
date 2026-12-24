package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CentralNewsCollectorTest {
    @Test
    fun registersEveryOfficialRssCategoryIncludingEntertainment() {
        assertEquals(11, CentralNewsCollector.sources.size)
        assertTrue(CentralNewsCollector.sources.any { it.second == "https://feeds.feedburner.com/rsscna/stars" })
    }

    @Test
    fun includesChineseAndJapaneseOfficialAtomFeeds() {
        assertEquals(2, CentralNewsCollector.atomFeeds.size)
        assertTrue(CentralNewsCollector.atomFeedUrls.contains("https://www.cna.com.tw/atomfeed_cfp.xml"))
        assertTrue(CentralNewsCollector.atomFeedUrls.contains("https://japan.focustaiwan.tw/atomfeed_JpnWeb.xml"))
    }

    @Test
    fun includesAllPublicCnaVideoIndexPagesWithoutMediaUrls() {
        assertEquals(8, CentralNewsCollector.videoIndexPages.size)
        assertTrue(CentralNewsCollector.videoIndexUrls.contains("https://www.cna.com.tw/video/latest"))
        assertTrue(CentralNewsCollector.videoIndexUrls.contains("https://www.cna.com.tw/video/project/238"))
    }

    @Test
    fun includesAllFourOfficialFocusTaiwanLanguagesAndSpecialistIndexes() {
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://focustaiwan.tw/news" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://japan.focustaiwan.tw/news" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://indonesia.focustaiwan.tw/news" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://espanol.focustaiwan.tw/news" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://netzero.cna.com.tw/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://howlife.cna.com.tw/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/list/4906/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/list/4910/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/list/5023/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/about/open.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4374.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4724.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4215.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4478.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4479.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/3603.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/topic/newstopic/4804.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/list/newstopic.aspx" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/culture/topic/213" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/culture/topic/214" })
    }

    @Test
    fun publicIndexPagesIncludeGlobalCentralCategoriesAndHowLife() {
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/list/4907/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://newsworld.com.tw/list/5132/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://howlife.cna.com.tw/" })
        assertTrue(CentralNewsCollector.publicIndexPages.any { it.second == "https://www.cna.com.tw/culture/" })
    }

    @Test
    fun includesTheOfficialCnaPodcastFeed() {
        assertEquals(1, CentralNewsCollector.podcastSources.size)
        assertEquals("https://feed.firstory.me/rss/user/ckr5rwe5o9zaj0812nm4bz3ak", CentralNewsCollector.podcastFeed)
    }

    @Test
    fun everyRegisteredSourceUrlIsUnique() {
        assertEquals(CentralNewsCollector.allSources.size, CentralNewsCollector.allSources.map { it.second }.distinct().size)
    }
    @Test
    fun includesTheOfficialFullNewsSitemapAsOneIndexSource() {
        assertTrue(CentralNewsCollector.allSources.any { it.second == CentralNewsCollector.googleNewsSitemap })
        assertEquals(110, CentralNewsCollector.allSources.size)
    }

    @Test
    fun acceptsCnaNewsUrlsFromTheOfficialSitemapAndRejectsForeignHosts() {
        assertEquals("https://www.cna.com.tw/news/aopl/202612240156.aspx",
            CnaSitemapCollector.normalizeSitemapArticleUrl("https://www.cna.com.tw/news/aopl/202612240156.aspx"))
        assertEquals("https://www.cna.com.tw/newsworld/article/20261224n008/",
            CnaSitemapCollector.normalizeSitemapArticleUrl("https://www.cna.com.tw/newsworld/article/20261224n008/"))
        assertEquals("https://netzero.cna.com.tw/news/202612210291/",
            CnaSitemapCollector.normalizeSitemapArticleUrl("https://netzero.cna.com.tw/news/202612210291/"))
        assertEquals("", CnaSitemapCollector.normalizeSitemapArticleUrl("https://example.com/news/aopl/202612240156.aspx"))
    }

}
