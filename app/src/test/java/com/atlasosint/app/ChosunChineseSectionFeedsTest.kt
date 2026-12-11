package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChosunChineseSectionFeedsTest {
    @Test
    fun registersEveryChineseSiteSectionAndTheAllArticlesListing() {
        assertEquals(
            listOf("韩半岛", "两岸三地", "国际", "经济", "评论", "韩流广场", "全部文章"),
            ChosunChineseSectionFeeds.all.map { it.sectionName }
        )
        assertEquals(
            "https://cnnews.chosun.com/client/news/lst.asp?cate=C01&mcate=M1001",
            ChosunChineseSectionFeeds.all.first().listingUrl
        )
        assertEquals(
            "https://cnnews.chosun.com/client/news/all_lst.asp",
            ChosunChineseSectionFeeds.all.last().listingUrl
        )
    }

    @Test
    fun parsesChineseTitlesSummariesDatesAndOriginalArticleLinks() {
        val html = """
            <html><body>
              <div class="articleList"><ul>
                <li class="articleListPassNews_m"><div class="txt">
                  <a href="/client/news/viw.asp?nNewsNumb=20261265821&amp;cate=C01&amp;mcate=M1001">
                    <strong>测试新闻标题</strong>
                    <em>测试摘要内容</em>
                    <p>更长的文章导语内容。</p>
                    <span>记者甲 | 2026-12-10</span>
                  </a>
                </div></li>
              </ul></div>
            </body></html>
        """.trimIndent()

        val articles = ChosunChineseSectionFeeds.parse(
            html,
            "https://cnnews.chosun.com/client/news/lst.asp?cate=C01&mcate=M1001",
            "韩半岛"
        )

        assertEquals(1, articles.size)
        assertEquals("测试新闻标题", articles.single().title)
        assertEquals("测试摘要内容", articles.single().summary)
        assertEquals("2026-12-10T00:00:00.000Z", articles.single().publishedAt)
        assertEquals(
            "https://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=20261265821&cate=C01&mcate=M1001",
            articles.single().link
        )
        assertEquals("朝鲜日报中文网·韩半岛", articles.single().publisher)
    }

    @Test
    fun rejectsNonOriginalOrMalformedArticleLinksAndDeduplicates() {
        val html = """
            <a href="https://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=123">
              <strong>有效文章</strong><em>摘要</em>
            </a>
            <a href="https://cnnews.chosun.com.evil.example/client/news/viw.asp?nNewsNumb=456">
              <strong>伪造域名</strong>
            </a>
            <a href="http://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=789">
              <strong>非 HTTPS</strong>
            </a>
            <a href="https://cnnews.chosun.com/client/news/lst.asp?cate=C01">
              <strong>栏目页</strong>
            </a>
            <a href="https://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=123">
              <strong>有效文章</strong><em>摘要</em>
            </a>
        """.trimIndent()

        val articles = ChosunChineseSectionFeeds.parse(
            html,
            "https://cnnews.chosun.com/client/news/lst.asp",
            "韩流广场"
        )

        assertEquals(1, articles.size)
        assertEquals("有效文章", articles.single().title)
        assertTrue(articles.single().link.contains("nNewsNumb=123"))
        assertFalse(articles.single().publisher.contains("未知"))
    }
    @Test
    fun attributesChosunChineseOriginalArticleUrlsToTheChineseSite() {
        assertEquals(
            "朝鲜日报中文网",
            NewsRssFeeds.sourceNameForArticleUrl(
                "https://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=20261265821"
            )
        )
        assertEquals(
            "未知来源",
            NewsRssFeeds.sourceNameForArticleUrl(
                "https://cnnews.chosun.com/client/news/lst.asp?cate=C01"
            )
        )
    }

    @Test
    fun registersTheExistingThirdPartyChosunChineseAggregateRss() {
        val feed = NewsRssFeeds.all.single { it.sourceName == "朝鲜日报中文网（FeedX 综合 RSS）" }
        assertEquals("https://feedx.net/rss/chosun.xml", feed.url)
        assertTrue(feed.acceptsArticleLink(
            "https://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=20261265821"
        ))
        assertFalse(feed.acceptsArticleLink("https://www.chosun.com/politics/example/"))
        assertFalse(feed.acceptsArticleLink("http://cnnews.chosun.com/client/news/viw.asp?nNewsNumb=123"))
    }

}
