package com.atlasosint.app

import android.text.Html
import android.util.Xml
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

internal data class ParsedRssArticle(
    val title: String,
    val link: String,
    val publishedAt: String,
    val summary: String,
    val content: String,
    val publisher: String,
    val contentCoverage: ArticleContentCoverage,
    val identity: String = ""
)

/** Keeps RSS summary fields separate; no RSS field is treated as verified full article text. */
internal object NewsRssArticleParser {
    private const val CONTENT_MODULE_NAMESPACE = "http://purl.org/rss/1.0/modules/content/"
    private const val ATOM_NAMESPACE = "http://www.w3.org/2005/Atom"
    private const val RDF_NAMESPACE = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
    private const val MAX_SUMMARY_LENGTH = 400
    private const val MAX_CONTENT_LENGTH = 100_000
    internal const val MAX_FEED_BYTES = 2 * 1024 * 1024

    fun parse(input: InputStream, feed: NewsRssFeed): List<ParsedRssArticle> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            // RSS feeds are untrusted input: do not process document declarations or DTD entities.
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setInput(BoundedInputStream(input, MAX_FEED_BYTES.toLong()), null)
        }
        val articles = mutableListOf<ParsedRssArticle>()
        var rootElement = ""
        var rootNamespace = ""
        var rssVersion = ""
        var hasRssChannel = false
        var rssChannelDepth = -1
        var rssHasTitle = false
        var rssHasLink = false
        var rssHasDescription = false
        var atomHasId = false
        var atomHasTitle = false
        var atomHasUpdated = false
        var insideEntry = false
        var title = ""
        var link = ""
        val atomLinkCandidates = mutableListOf<AtomLinkCandidate>()
        var publishedAt = ""
        var summary = ""
        var syndicatedBody = ""
        var sourceUrl = ""
        var entryIdentity = ""
        var entryIdentityIsAtom = false

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (rootElement.isEmpty()) {
                        rootElement = tag
                        rootNamespace = parser.namespace.orEmpty()
                        if (tag == "rss") rssVersion = parser.getAttributeValue(null, "version").orEmpty()
                    }
                    val namespace = parser.namespace.orEmpty()
                    if (rootElement == "rss" && namespace.isBlank() && tag == "channel" && parser.depth == 2) {
                        hasRssChannel = true
                        rssChannelDepth = parser.depth
                    }
                    if (tag == "item" || tag == "entry") {
                        insideEntry = true
                        title = ""
                        link = ""
                        atomLinkCandidates.clear()
                        publishedAt = ""
                        summary = ""
                        syndicatedBody = ""
                        sourceUrl = ""
                        entryIdentity = ""
                        entryIdentityIsAtom = false
                    } else if (insideEntry) {
                        when (tag) {
                            "author" -> Unit
                            "title" -> title = readElementText(parser).trim()
                            "source" -> {
                                sourceUrl = parser.getAttributeValue(null, "url").orEmpty()
                                parser.nextText()
                            }
                            "guid", "id" -> {
                                if (tag == "guid" || namespace == ATOM_NAMESPACE) {
                                    entryIdentity = parser.nextText().trim()
                                    entryIdentityIsAtom = tag == "id"
                                }
                            }
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                if (namespace == ATOM_NAMESPACE || href != null) {
                                    if (!href.isNullOrBlank()) {
                                        atomLinkCandidates += AtomLinkCandidate(
                                            href = href.trim(),
                                            rel = parser.getAttributeValue(null, "rel")?.trim()?.lowercase(Locale.ROOT),
                                            type = parser.getAttributeValue(null, "type")?.trim()?.lowercase(Locale.ROOT)
                                        )
                                    }
                                } else {
                                    link = parser.nextText().trim()
                                }
                            }
                            "pubdate", "published", "updated" -> publishedAt = parser.nextText().trim()
                            "description", "summary" -> {
                                val value = cleanArticleText(readElementText(parser))
                                if (value.length > summary.length) summary = value
                            }
                            "encoded" -> {
                                if (namespace == CONTENT_MODULE_NAMESPACE) {
                                    val value = cleanArticleText(readElementText(parser))
                                    if (value.length > syndicatedBody.length) syndicatedBody = value
                                }
                            }
                            "content" -> {
                                if (namespace == ATOM_NAMESPACE || namespace.isBlank()) {
                                    val value = cleanArticleText(readElementText(parser))
                                    if (value.length > syndicatedBody.length) syndicatedBody = value
                                }
                            }
                        }
                    } else if (rootElement == "rss" && namespace.isBlank() &&
                        rssChannelDepth > 0 && parser.depth == rssChannelDepth + 1
                    ) {
                        when (tag) {
                            "title" -> { rssHasTitle = readElementText(parser).isNotBlank() }
                            "link" -> { rssHasLink = readElementText(parser).isNotBlank() }
                            "description" -> { rssHasDescription = readElementText(parser).isNotBlank() }
                        }
                    } else if (rootElement == "feed" && namespace == ATOM_NAMESPACE &&
                        parser.depth == 2
                    ) {
                        when (tag) {
                            "id" -> atomHasId = readElementText(parser).isNotBlank()
                            "title" -> atomHasTitle = readElementText(parser).isNotBlank()
                            "updated" -> atomHasUpdated = readElementText(parser).isNotBlank()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (insideEntry && (tag == "item" || tag == "entry")) {
                        val selectedLink = selectAtomAlternateLink(atomLinkCandidates) ?: link
                        val canonicalLink = feed.canonicalizeArticleLink(selectedLink)
                        if (title.isNotBlank() && feed.acceptsArticleLink(canonicalLink, sourceUrl)) {
                            val hasBodyField = syndicatedBody.isNotBlank()
                            val availableText = if (hasBodyField) syndicatedBody else summary
                            val coverage = when {
                                hasBodyField -> ArticleContentCoverage.RSS_SYNDICATED
                                summary.isNotBlank() -> ArticleContentCoverage.SUMMARY_ONLY
                                else -> ArticleContentCoverage.UNKNOWN
                            }
                            articles += ParsedRssArticle(
                                title = title,
                                link = canonicalLink,
                                publishedAt = NewsPublicationTime.normalize(publishedAt),
                                summary = (summary.ifBlank { availableText }).take(MAX_SUMMARY_LENGTH),
                                content = availableText.take(MAX_CONTENT_LENGTH),
                                publisher = feed.sourceName,
                                contentCoverage = coverage,
                                identity = entryIdentity.takeIf { it.isNotBlank() }?.let {
                                    if (entryIdentityIsAtom) "atom:$it" else "rss:${feed.url}|$it"
                                }.orEmpty()
                            )
                        }
                        insideEntry = false
                    }
                }
            }
        }
        val validRoot = when (rootElement) {
            "rss" -> rootNamespace.isBlank() && rssVersion == "2.0" && hasRssChannel
            "feed" -> rootNamespace == ATOM_NAMESPACE
            // RSS 1.0 requires an RDF root and at least one item in each document.
            "rdf" -> rootNamespace == RDF_NAMESPACE && articles.isNotEmpty()
            else -> false
        }
        if (!validRoot) throw IOException("响应不是有效的 RSS/Atom XML 文档")
        if (articles.isEmpty()) {
            val validEmptyFeed = when (rootElement) {
                "rss" -> rssHasTitle && rssHasLink && rssHasDescription
                "feed" -> atomHasId && atomHasTitle && atomHasUpdated
                else -> false
            }
            if (!validEmptyFeed) {
                throw IOException("空新闻源缺少 RSS/Atom 规范要求的频道元数据")
            }
        }
        // A structurally valid RSS/Atom feed may contain zero entries.
        return articles
    }


    private data class AtomLinkCandidate(
        val href: String,
        val rel: String?,
        val type: String?
    )

    /**
     * Atom defaults an omitted rel to alternate. Prefer an explicit HTML alternate,
     * then an alternate with unspecified media type. Never let self/enclosure/related
     * links or non-HTML representations replace the article URL.
     */
    private fun selectAtomAlternateLink(candidates: List<AtomLinkCandidate>): String? {
        val alternates = candidates.filter { it.rel.isNullOrBlank() || it.rel == "alternate" }
        return alternates.firstOrNull { it.type?.substringBefore(';') == "text/html" }?.href
            ?: alternates.firstOrNull { it.type?.substringBefore(';') == "application/xhtml+xml" }?.href
            ?: alternates.firstOrNull { it.type.isNullOrBlank() }?.href
    }

    /**
     * Enforces a hard byte ceiling before the XML parser can buffer an unbounded feed.
     * One extra byte is probed at the boundary so an exactly-sized stream is accepted.
     */
    private class BoundedInputStream(
        input: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(input) {
        private var bytesRead = 0L

        override fun read(): Int {
            if (bytesRead >= maxBytes) {
                val extra = super.read()
                if (extra == -1) return -1
                throw IOException("RSS 响应超过 ${maxBytes} 字节上限")
            }
            val value = super.read()
            if (value != -1) bytesRead++
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (bytesRead >= maxBytes) return read().let { if (it == -1) -1 else it }
            val allowed = minOf(length.toLong(), maxBytes - bytesRead).toInt()
            val count = super.read(buffer, offset, allowed)
            if (count > 0) bytesRead += count
            return count
        }
    }

    /**
     * Reads text recursively until the matching end tag. Atom XHTML content may contain
     * nested div/p/em elements, so nextText() is not valid for that mixed content.
     * XmlPullParser.next() coalesces text/CDATA and exposes nested element boundaries.
     */
    private fun readElementText(parser: XmlPullParser): String {
        val result = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> if (depth > 0) result.append(parser.text)
            }
        }
        return result.toString()
    }

    private fun cleanArticleText(raw: String): String =
        Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_CONTENT_LENGTH)
}
