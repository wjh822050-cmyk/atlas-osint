package com.atlasosint.app

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewsRssArticleParserTest {
    private val feed = NewsRssFeed("https://feeds.example.com/news.xml", "示例新闻源", "example.com")

    @Test
    fun descriptionOnlyFeedIsNotMistakenForVerifiedFullText() {
        val xml = """<rss version="2.0"><channel><item>
            <title>能源供应中断</title><link>https://example.com/article/1</link>
            <description><![CDATA[多个国家出现持续能源供应中断，工业和居民生活受到严重影响。]]></description>
            </item></channel></rss>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()
        assertEquals("多个国家出现持续能源供应中断，工业和居民生活受到严重影响。", article.summary)
        assertEquals(article.summary, article.content)
        assertEquals(ArticleContentCoverage.SUMMARY_ONLY, article.contentCoverage)
    }

    @Test
    fun contentEncodedIsKeptSeparateButNotClaimedAsVerifiedFullText() {
        val xml = """<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
            <channel><item><title>能源供应中断</title><link>https://example.com/article/2</link>
            <description><![CDATA[简短摘要。]]></description>
            <content:encoded><![CDATA[正文供稿内容第一段。正文供稿内容第二段，包含更多背景和影响。]]></content:encoded>
            </item></channel></rss>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()
        assertEquals("简短摘要。", article.summary)
        assertTrue(article.content.startsWith("正文供稿内容第一段。"))
        assertEquals(ArticleContentCoverage.RSS_SYNDICATED, article.contentCoverage)
    }
}
