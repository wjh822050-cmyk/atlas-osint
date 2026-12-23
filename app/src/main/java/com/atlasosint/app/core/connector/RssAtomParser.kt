package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.ContentType
import com.atlasosint.app.core.model.PublicRecord
import com.atlasosint.app.core.model.SourceDescriptor
import java.io.ByteArrayInputStream
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser

/** Pure feed parsing layer with no Android framework or network dependencies. */
class RssAtomParser {
    fun parse(bytes: ByteArray, source: SourceDescriptor, request: CollectionRequest): List<PublicRecord> {
        val parser = KXmlParser()
        // KXmlParser defaults to not processing document declarations; avoid unsupported feature toggles.
        parser.setInput(ByteArrayInputStream(bytes), null)
        val records = mutableListOf<PublicRecord>()
        var entryDepth = -1
        var title: String? = null
        var link: String? = null
        var body: String? = null
        var published: String? = null
        var language: String? = null
        val media = mutableListOf<String>()
        val rawFields = linkedMapOf<String, String>()
        var documentDepth = 0
        var sawRootElement = false

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    sawRootElement = true
                    documentDepth++
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (entryDepth == -1 && (tag == "item" || tag == "entry")) {
                        entryDepth = parser.depth
                        title = null; link = null; body = null; published = null; language = null
                        media.clear(); rawFields.clear()
                    } else if (entryDepth != -1) {
                        when (tag) {
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate") && link == null) {
                                    link = resolveUrl(source.canonicalUrl, href)
                                    rawFields["link"] = href
                                } else if (href.isNullOrBlank()) {
                                    val value = readElementText(parser).trim()
                                    if (value.isNotEmpty() && link == null) {
                                        link = resolveUrl(source.canonicalUrl, value)
                                        rawFields["link"] = value
                                    }
                                }
                            }
                            "title" -> {
                                title = readElementText(parser).trim().ifBlank { null }
                                title?.let { rawFields["title"] = it }
                            }
                            "description", "summary", "content", "encoded" -> {
                                val mediaUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                if (!mediaUrl.isNullOrBlank()) resolveUrl(source.canonicalUrl, mediaUrl)?.let(media::add)
                                val value = readElementText(parser).trim()
                                if (value.isNotEmpty()) body = value
                                rawFields[tag] = value
                            }
                            "pubdate", "published", "updated", "date" -> {
                                published = readElementText(parser).trim()
                                rawFields[tag] = published.orEmpty()
                            }
                            "language" -> {
                                language = readElementText(parser).trim().ifBlank { null }
                                rawFields[tag] = language.orEmpty()
                            }
                            "enclosure", "thumbnail" -> {
                                val mediaUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                if (!mediaUrl.isNullOrBlank()) {
                                    resolveUrl(source.canonicalUrl, mediaUrl)?.let(media::add)
                                    rawFields[tag] = mediaUrl
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    documentDepth--
                    if (documentDepth < 0) {
                        throw IllegalArgumentException("Malformed XML: unexpected closing element")
                    }
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (entryDepth != -1 && parser.depth == entryDepth && (tag == "item" || tag == "entry")) {
                        if (!link.isNullOrBlank() && (title != null || body != null || media.isNotEmpty())) {
                            val publishedAt = parseDate(published)
                            if (request.since == null || publishedAt == null || !publishedAt.isBefore(request.since)) {
                                val contentHash = sha256(listOf(title.orEmpty(), body.orEmpty()).joinToString("\u0000"))
                                records += PublicRecord(
                                    id = sha256("$link|$contentHash"),
                                    sourceId = source.id,
                                    canonicalUrl = link!!,
                                    title = title,
                                    text = body,
                                    mediaUrls = media.distinct(),
                                    languageTag = language ?: source.languages.firstOrNull(),
                                    contentType = ContentType.ARTICLE,
                                    publishedAt = publishedAt,
                                    collectedAt = Instant.now(),
                                    contentHash = contentHash,
                                    metadata = mapOf("feed_url" to source.canonicalUrl, "feed_format" to "rss-atom"),
                                    rawPayload = rawFields.entries.joinToString(prefix = "{", postfix = "}") {
                                        "\"${escapeJson(it.key)}\":\"${escapeJson(it.value)}\""
                                    }
                                )
                            }
                        }
                        entryDepth = -1
                        if (records.size >= request.itemLimit) break
                    }
                }
            }
        }
        if (parser.eventType == XmlPullParser.END_DOCUMENT && (!sawRootElement || documentDepth != 0)) {
            throw IllegalArgumentException("Malformed XML: document ended before all elements were closed")
        }
        return records
    }

    private fun readElementText(parser: XmlPullParser): String {
        val startDepth = parser.depth
        val text = StringBuilder()
        while (true) {
            when (parser.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> text.append(parser.text)
                XmlPullParser.END_TAG -> if (parser.depth == startDepth) return text.toString()
                XmlPullParser.END_DOCUMENT -> return text.toString()
            }
        }
    }

    private fun resolveUrl(base: String, value: String): String? = runCatching {
        URI(base).resolve(value.trim()).toString().takeIf {
            val uri = URI(it)
            (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
        }
    }.getOrNull()

    private fun parseDate(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return runCatching { Instant.parse(value) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
    }

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
