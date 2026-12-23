package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.AccessStatus
import com.atlasosint.app.core.model.SourceDescriptor
import com.atlasosint.app.core.model.SourceKind
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class RssAtomParserTest {
    private val parser = RssAtomParser()
    private val source = SourceDescriptor(
        id = "test-feed", name = "Test feed",
        canonicalUrl = "https://example.org/news/feed.xml",
        kind = SourceKind.NEWS, languages = setOf("en"),
        accessMethods = setOf(AccessMethod.RSS_ATOM), accessStatus = AccessStatus.PUBLIC
    )

    @Test fun parsesRssFieldsAndEnclosure() {
        val xml = """<rss version="2.0"><channel><item>
            <title>Example headline</title><link>/story/1</link><description>Story body</description>
            <pubDate>Mon, 02 Jan 2006 15:04:05 GMT</pubDate>
            <enclosure url="/media/photo.jpg" type="image/jpeg"/>
            </item></channel></rss>"""
        val record = parser.parse(xml.toByteArray(), source, CollectionRequest()).single()
        assertEquals("Example headline", record.title)
        assertEquals("Story body", record.text)
        assertEquals("https://example.org/story/1", record.canonicalUrl)
        assertEquals("https://example.org/media/photo.jpg", record.mediaUrls.single())
        assertEquals(Instant.parse("2006-01-02T15:04:05Z"), record.publishedAt)
        assertTrue(record.rawPayload!!.contains("Example headline"))
    }

    @Test fun parsesAtomHrefAndSummary() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><entry>
            <title>Atom item</title><link rel="alternate" href="https://example.org/a"/>
            <summary>Résumé</summary><published>2026-12-20T10:00:00Z</published>
            </entry></feed>"""
        val record = parser.parse(xml.toByteArray(), source, CollectionRequest()).single()
        assertEquals("Atom item", record.title)
        assertEquals("Résumé", record.text)
        assertEquals("https://example.org/a", record.canonicalUrl)
    }

    @Test fun readsNestedXhtmlText() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom" xmlns:xhtml="http://www.w3.org/1999/xhtml">
            <entry><title>Nested</title><link href="nested"/>
            <content type="xhtml"><xhtml:div>Alpha <xhtml:b>bold</xhtml:b> omega</xhtml:div></content>
            </entry></feed>"""
        val record = parser.parse(xml.toByteArray(), source, CollectionRequest()).single()
        assertTrue(record.text!!.contains("Alpha"))
        assertTrue(record.text!!.contains("bold"))
        assertTrue(record.text!!.contains("omega"))
    }

    @Test fun resolvesRelativeLinksAndHonorsItemLimit() {
        val xml = """<rss><channel><item><title>One</title><link>one</link></item>
            <item><title>Two</title><link>two</link></item></channel></rss>"""
        val records = parser.parse(xml.toByteArray(), source, CollectionRequest(itemLimit = 1))
        assertEquals(1, records.size)
        assertEquals("https://example.org/news/one", records.single().canonicalUrl)
    }

    @Test fun appliesSinceFilter() {
        val xml = """<rss><channel>
            <item><title>Old</title><link>/old</link><pubDate>Mon, 02 Jan 2006 15:04:05 GMT</pubDate></item>
            <item><title>New</title><link>/new</link><pubDate>2026-12-22T12:00:00Z</pubDate></item>
            </channel></rss>"""
        val records = parser.parse(xml.toByteArray(), source,
            CollectionRequest(since = Instant.parse("2026-12-01T00:00:00Z")))
        assertEquals(listOf("New"), records.map { it.title })
    }

    @Test fun emptyFeedReturnsNoRecords() {
        assertTrue(parser.parse("<rss><channel/></rss>".toByteArray(), source, CollectionRequest()).isEmpty())
    }

    @Test fun malformedXmlFails() {
        try {
            parser.parse("<rss><channel><item>".toByteArray(), source, CollectionRequest())
            fail("Malformed XML should fail")
        } catch (_: Exception) { }
    }

    @Test fun doctypeAndExternalEntityAreNotExpanded() {
        val xml = """<!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <rss><channel><item><title>&xxe;</title><link>/x</link></item></channel></rss>"""
        try {
            val records = parser.parse(xml.toByteArray(), source, CollectionRequest())
            assertTrue(records.isEmpty() || records.single().title.orEmpty().isBlank())
        } catch (_: Exception) { }
    }

    private fun fixture(name: String): ByteArray =
        javaClass.getResourceAsStream("/feeds/" + name)!!.use { it.readBytes() }

    @Test fun parsesRealRssXmlFixture() {
        val record = parser.parse(fixture("rss2.xml"), source, CollectionRequest()).single()
        assertEquals("Field report", record.title)
        assertEquals("Full report body.", record.text)
        assertEquals("https://example.org/news/report-1", record.canonicalUrl)
        assertEquals("https://example.org/images/report.jpg", record.mediaUrls.single())
        assertEquals("en", record.languageTag)
    }

    @Test fun parsesRealAtomXmlFixture() {
        val record = parser.parse(fixture("atom.xml"), source, CollectionRequest()).single()
        assertEquals("Atom briefing", record.title)
        assertEquals("https://example.org/briefing/2", record.canonicalUrl)
        assertEquals("Briefing summary.", record.text)
        assertEquals(Instant.parse("2026-12-22T08:30:00Z"), record.publishedAt)
    }

    @Test fun parsesRealAtomXhtmlFixture() {
        val record = parser.parse(fixture("atom-xhtml.xml"), source, CollectionRequest()).single()
        assertTrue(record.text!!.contains("Alpha"))
        assertTrue(record.text!!.contains("bold"))
        assertTrue(record.text!!.contains("omega"))
    }

    @Test fun rawPayloadEscapesJsonValues() {
        val xml = """<rss><channel><item><title>A &quot;quoted&quot; title</title><link>/quoted</link></item></channel></rss>"""
        val payload = parser.parse(xml.toByteArray(), source, CollectionRequest()).single().rawPayload!!
        assertTrue(payload.startsWith("{") && payload.endsWith("}"))
        assertTrue(payload.contains("\\\"title\\\":\\\"A \\\\\\\"quoted\\\\\\\" title\\\""))
        assertFalse(payload.contains("$title"))
    }
}
