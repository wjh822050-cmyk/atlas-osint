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
    fun validEmptyRssFeedReturnsAnEmptyList() {
        val xml = """<rss version="2.0"><channel>
            <title>示例源</title><link>https://feeds.example.com/</link>
            <description>测试新闻源</description>
            </channel></rss>"""
        assertTrue(NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).isEmpty())
    }

    @Test(expected = IOException::class)
    fun rssDocumentWithoutVersionIsRejected() {
        val xml = """<rss><channel><title>示例源</title></channel></rss>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test(expected = IOException::class)
    fun rssDocumentWithoutChannelIsRejected() {
        val xml = """<rss version="2.0"><item><title>not a valid channel structure</title></item></rss>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test(expected = IOException::class)
    fun emptyRssOneZeroRdfDocumentIsRejectedBecauseItMustContainAnItem() {
        val xml = """<rdf:RDF
            xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
            xmlns="http://purl.org/rss/1.0/">
            <channel rdf:about="https://example.com/feed">
                <title>Example</title><link>https://example.com/</link>
                <description>Example feed</description>
                <items><rdf:Seq/></items>
            </channel>
            </rdf:RDF>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test
    fun validRssOneZeroRdfFeedWithAnItemIsAccepted() {
        val xml = """<rdf:RDF
            xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
            xmlns="http://purl.org/rss/1.0/">
            <channel rdf:about="https://example.com/feed">
                <title>Example</title><link>https://example.com/</link>
                <description>Example feed</description>
                <items><rdf:Seq><rdf:li resource="https://example.com/article/1"/></rdf:Seq></items>
            </channel>
            <item rdf:about="https://example.com/article/1">
                <title>RDF item</title><link>https://example.com/article/1</link>
                <description>Summary</description>
            </item>
            </rdf:RDF>"""
        assertEquals(
            "https://example.com/article/1",
            NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single().link
        )
    }

    @Test
    fun validEmptyAtomFeedReturnsAnEmptyList() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <id>tag:example.com,2026:feed</id><title>示例源</title>
            <updated>2026-12-16T08:00:00Z</updated>
            </feed>"""
        assertTrue(NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).isEmpty())
    }

    @Test
    fun emptyAtomFeedWithXhtmlTitleIsStillRecognizedAsValid() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <id>tag:example.com,2026:feed</id>
            <title type="xhtml"><div xmlns="http://www.w3.org/1999/xhtml">Example</div></title>
            <updated>2026-12-16T08:00:00Z</updated>
            </feed>"""
        assertTrue(NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).isEmpty())
    }

    @Test(expected = IOException::class)
    fun emptyRssFeedMissingRequiredChannelMetadataIsRejected() {
        val xml = """<rss version="2.0"><channel><title>不完整源</title></channel></rss>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test(expected = IOException::class)
    fun emptyAtomFeedMissingRequiredMetadataIsRejected() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><title>不完整源</title></feed>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test(expected = IOException::class)
    fun nonFeedXmlDocumentIsRejected() {
        val xml = """<html><body>not a feed</body></html>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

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
        assertEquals("", article.identity)
    }

    @Test
    fun rssGuidIsStoredAsFeedScopedStableIdentity() {
        val xml = """<rss version="2.0"><channel><item>
            <title>GUID 新闻</title><link>https://example.com/article/guid</link>
            <guid isPermaLink="false">tag:example.com,2026:news-42</guid>
            <description>摘要</description>
            </item></channel></rss>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()
        assertEquals("rss:${feed.url}|tag:example.com,2026:news-42", article.identity)
    }

    @Test
    fun atomIdIsStoredAsFeedScopedStableIdentity() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><entry>
            <title>Atom ID 新闻</title><id>tag:example.com,2026:entry-8</id>
            <link href="https://example.com/article/atom-id"/><summary>摘要</summary>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()
        assertEquals("atom:tag:example.com,2026:entry-8", article.identity)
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
    fun atomAlternateHtmlWinsOverLaterSelfAndEnclosureLinks() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>文章链接选择</title>
            <link rel="alternate" type="text/html" href="https://example.com/article/correct"/>
            <link rel="self" type="application/atom+xml" href="https://example.com/feed/entry/1"/>
            <link rel="enclosure" type="application/pdf" href="https://example.com/files/report.pdf"/>
            <summary>测试摘要。</summary>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()

        assertEquals("https://example.com/article/correct", article.link)
    }

    @Test
    fun atomNonHtmlAlternateDoesNotOverrideHtmlAlternateRegardlessOfOrder() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>文章链接顺序</title>
            <link rel="alternate" type="application/json" href="https://example.com/article/data.json"/>
            <link rel="alternate" type="text/html" href="https://example.com/article/html"/>
            <summary>测试摘要。</summary>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()

        assertEquals("https://example.com/article/html", article.link)
    }

    @Test
    fun atomAlternateWithoutMediaTypeIsAcceptedWhenNoHtmlTypeExists() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>默认文章链接</title>
            <link href="https://example.com/article/default"/>
            <link rel="self" href="https://example.com/feed/entry/2"/>
            <summary>测试摘要。</summary>
            </entry></feed>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()

        assertEquals("https://example.com/article/default", article.link)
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


    @Test
    fun doctypeAndExternalDtdAreIgnored() {
        val xml = """<!DOCTYPE rss SYSTEM "file:///etc/passwd">
            <rss version="2.0"><channel><item><title>安全测试</title>
            <link>https://example.com/article/doctype</link>
            <description>安全摘要。</description>
            </item></channel></rss>"""
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed).single()

        assertEquals("安全摘要。", article.summary)
    }

    @Test(expected = org.xmlpull.v1.XmlPullParserException::class)
    fun malformedXmlIsRejected() {
        val xml = """<rss version="2.0"><channel><item>
            <title>不完整条目</item></channel></rss>"""
        NewsRssArticleParser.parse(ByteArrayInputStream(xml.toByteArray()), feed)
    }

    @Test
    fun exactlyMaximumSizedFeedIsAccepted() {
        val prefix = """<rss version="2.0"><channel><item>
            <title>边界测试</title><link>https://example.com/article/boundary</link>
            <description>刚好达到字节上限。</description>
            </item>"""
        val suffix = """</channel></rss>"""
        val paddingSize = NewsRssArticleParser.MAX_FEED_BYTES -
            prefix.toByteArray(Charsets.UTF_8).size -
            suffix.toByteArray(Charsets.UTF_8).size
        assertTrue("Fixture must fit the configured feed limit", paddingSize >= 0)
        val xml = prefix + " ".repeat(paddingSize) + suffix
        val bytes = xml.toByteArray(Charsets.UTF_8)
        assertEquals(NewsRssArticleParser.MAX_FEED_BYTES, bytes.size)

        val article = NewsRssArticleParser.parse(ByteArrayInputStream(bytes), feed).single()
        assertEquals("边界测试", article.title)
    }

    @Test
    fun xmlDeclarationEncodingIsRespected() {
        val xml = """<?xml version="1.0" encoding="ISO-8859-1"?>
            <rss version="2.0"><channel><item><title>Encoding</title>
            <link>https://example.com/article/encoding</link>
            <description>café</description>
            </item></channel></rss>"""
        val bytes = xml.toByteArray(Charsets.ISO_8859_1)
        val article = NewsRssArticleParser.parse(ByteArrayInputStream(bytes), feed).single()

        assertEquals("café", article.summary)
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
