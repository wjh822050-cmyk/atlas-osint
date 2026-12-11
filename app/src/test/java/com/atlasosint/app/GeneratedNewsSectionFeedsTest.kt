package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedNewsSectionFeedsTest {
    @Test
    fun registersCctvAndXinhuaEditorialSections() {
        assertEquals(12, GeneratedNewsSectionFeeds.all.count { it.site == GeneratedNewsSite.CCTV })
        assertEquals(36, GeneratedNewsSectionFeeds.all.count { it.site == GeneratedNewsSite.XINHUA })
        assertTrue(GeneratedNewsSectionFeeds.all.any { it.publisher == "央视新闻·国际" })
        assertTrue(GeneratedNewsSectionFeeds.all.any { it.publisher == "新华社·评论" })
        assertTrue(GeneratedNewsSectionFeeds.all.all { it.listingUrl.startsWith("https://") })
    }

    @Test
    fun parsesCctvArticleAndDateFromItsSectionPage() {
        val source = GeneratedNewsSectionFeeds.all.single { it.publisher == "央视新闻·国内" }
        val html = """
            <html><body><div class="news-item">
              <a href="/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml" title="央视国内新闻测试标题">
                <span>央视国内新闻测试标题</span>
              </a>
              <p>这是央视栏目页面中的新闻摘要。</p>
              <span>2026-12-11</span>
            </div></body></html>
        """.trimIndent()

        val articles = GeneratedNewsSectionFeeds.parse(html, source.listingUrl, source)

        assertEquals(1, articles.size)
        assertEquals("央视国内新闻测试标题", articles.single().title)
        assertEquals("2026-12-11T00:00:00.000Z", articles.single().publishedAt)
        assertEquals("https://news.cctv.cn/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml", articles.single().link)
        assertEquals("央视新闻·国内", articles.single().publisher)
    }

    @Test
    fun parsesXinhuaArticleAndDateFromItsSectionPage() {
        val source = GeneratedNewsSectionFeeds.all.single { it.publisher == "新华社·国际" }
        val html = """
            <html><body><div class="news-item">
              <a href="/world/20261211/0123456789abcdef0123456789abcdef/c.html" title="新华社国际新闻测试标题">
                <span>新华社国际新闻测试标题</span>
              </a>
              <p>这是新华网国际栏目中的新闻摘要。</p>
            </div></body></html>
        """.trimIndent()

        val articles = GeneratedNewsSectionFeeds.parse(html, source.listingUrl, source)

        assertEquals(1, articles.size)
        assertEquals("新华社国际新闻测试标题", articles.single().title)
        assertEquals("2026-12-11T00:00:00.000Z", articles.single().publishedAt)
        assertEquals("https://www.news.cn/world/20261211/0123456789abcdef0123456789abcdef/c.html", articles.single().link)
        assertEquals("新华社·国际", articles.single().publisher)
    }

    @Test
    fun acceptsBothOfficialCctvArticleHostFamilies() {
        assertTrue(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "https://news.cctv.cn/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml",
                GeneratedNewsSite.CCTV
            )
        )
        assertTrue(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "https://news.cctv.com/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml",
                GeneratedNewsSite.CCTV
            )
        )
    }

    @Test
    fun rejectsForeignDomainsNonHttpsAndNonArticlePages() {
        assertFalse(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "https://news.cctv.cn.evil.example/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml",
                GeneratedNewsSite.CCTV
            )
        )
        assertFalse(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "http://news.cctv.cn/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml",
                GeneratedNewsSite.CCTV
            )
        )
        assertFalse(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "https://www.news.cn/world/index.html",
                GeneratedNewsSite.XINHUA
            )
        )
        assertFalse(
            GeneratedNewsSectionFeeds.isOriginalArticleUrl(
                "https://www.news.cn.evil.example/world/20261211/0123456789abcdef0123456789abcdef/c.html",
                GeneratedNewsSite.XINHUA
            )
        )
    }

    @Test
    fun existingXinhuaAggregateFeedAcceptsNestedSectionArticleUrls() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "新华社" }
        assertTrue(
            feed.acceptsArticleLink(
                "https://www.news.cn/world/20261211/0123456789abcdef0123456789abcdef/c.html"
            )
        )
    }

    @Test
    fun attributesNestedXinhuaAndCctvArticlesToTheirOriginalPublishers() {
        assertEquals(
            "新华社",
            NewsRssFeeds.sourceNameForArticleUrl(
                "https://www.news.cn/world/20261211/0123456789abcdef0123456789abcdef/c.html"
            )
        )
        assertEquals(
            "央视新闻",
            NewsRssFeeds.sourceNameForArticleUrl(
                "https://finance.cctv.cn/2026/12/11/ARTInPsPgfEoU5Tufs3iDlGr261211.shtml"
            )
        )
    }
}
