package com.atlasosint.app

import java.io.ByteArrayInputStream
import java.io.IOException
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
    @Test
    fun atomHrefLinkAndContentAreParsed() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>跨国能源事件</title>
            <link href="https://example.com/article/3"/>
            <updated>2026-12-15T10:00:00Z</updated>
            <summary>简短摘要。</summary>
            <content type="html"><![CDATA[Atom 订阅源正文片段。]]></content>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()
        assertEquals("https://example.com/article/3", article.link)
        assertEquals("简短摘要。", article.summary)
        assertEquals("Atom 订阅源正文片段。", article.content)
        assertEquals(ArticleContentCoverage.RSS_SYNDICATED, article.contentCoverage)
    }

    @Test
    fun atomXhtmlNestedContentIsReadWithoutParserFailure() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>跨国能源事件</title>
            <link href="https://example.com/article/5"/>
            <summary>简短摘要。</summary>
            <content type="xhtml"><div xmlns="http://www.w3.org/1999/xhtml">
                <p>多个国家出现持续能源供应中断。</p>
                <p><strong>工业和居民生活受到严重影响。</strong></p>
            </div></content>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()

        assertEquals("简短摘要。", article.summary)
        assertTrue(article.content.contains("多个国家出现持续能源供应中断。"))
        assertTrue(article.content.contains("工业和居民生活受到严重影响。"))
        assertEquals(ArticleContentCoverage.RSS_SYNDICATED, article.contentCoverage)
    }

    @Test(expected = IOException::class)
    fun oversizedFeedIsRejectedBeforeUnboundedXmlBuffering() {
        val oversizedText = "x".repeat(NewsRssArticleParser.MAX_FEED_BYTES + 1)
        val xml = """<rss version="2.0"><channel><item>
            <title>超大响应</title><link>https://example.com/article/4</link>
            <description>$oversizedText</description>
            </item></channel></rss>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

}
