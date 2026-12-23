package com.atlasosint.app.core.connector

import android.util.Xml
import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.ContentType
import com.atlasosint.app.core.model.PublicRecord
import com.atlasosint.app.core.model.SourceCandidate
import com.atlasosint.app.core.model.SourceDescriptor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

/**
 * First network adapter for public RSS 2.0 and Atom feeds.
 * Invoke from a worker thread, never from the Android main thread.
 */
class RssAtomConnector : PublicSourceConnector {
    override val id: String = "rss-atom-v1"

    override fun discover(seed: DiscoverySeed): List<SourceCandidate> =
        seed.startingUrls.distinct().map { url ->
            SourceCandidate(url, Instant.now(), "user_supplied_feed_url",
                rationale = "Explicit URL supplied for public RSS/Atom collection")
        }

    override fun collect(source: SourceDescriptor, request: CollectionRequest): CollectionBatch {
        require(AccessMethod.RSS_ATOM in source.accessMethods) {
            "Source is not registered for RSS/Atom access"
        }
        PublicNetworkAddress.requirePublicHttpUrl(source.canonicalUrl)
        val feedUrl = URL(source.canonicalUrl)
        require(feedUrl.protocol == "https" || feedUrl.protocol == "http") { "Only HTTP(S) feeds are supported" }
        val connection = (feedUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/atom+xml, application/rss+xml, application/xml, text/xml;q=0.9")
        }
        try {
            val code = connection.responseCode
            if (code in 300..399) throw IllegalStateException("Feed redirected; register its final public feed URL")
            if (code !in 200..299) throw IllegalStateException("Feed request failed with HTTP $code")
            if (connection.getHeaderFieldLong("Content-Length", -1L) > MAX_FEED_BYTES) {
                throw IllegalStateException("Feed exceeds the 4 MiB safety limit")
            }
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_FEED_BYTES) throw IllegalStateException("Feed exceeds the 4 MiB safety limit")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return CollectionBatch(parseFeed(bytes, source, request), completedAt = Instant.now())
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFeed(bytes: ByteArray, source: SourceDescriptor, request: CollectionRequest): List<PublicRecord> {
        val parser = Xml.newPullParser()
        // Android's pull parser does not resolve external entities by default; explicitly disable
        // document declarations where supported, without failing on unsupported optional features.
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        parser.setInput(ByteArrayInputStream(bytes), null)

        val records = mutableListOf<PublicRecord>()
        var entryDepth = -1
        var title: String? = null
        var link: String? = null
        var body: String? = null
        var published: String? = null
        var language: String? = null
        val media = mutableListOf<String>()
        var rawFields = JSONObject()

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (entryDepth == -1 && (tag == "item" || tag == "entry")) {
                        entryDepth = parser.depth
                        title = null; link = null; body = null; published = null; language = null
                        media.clear(); rawFields = JSONObject()
                    } else if (entryDepth != -1) {
                        when (tag) {
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate") && link == null) {
                                    link = resolveUrl(source.canonicalUrl, href)
                                    rawFields.put("link", href)
                                } else if (href.isNullOrBlank()) {
                                    val value = readElementText(parser).trim()
                                    if (value.isNotEmpty() && link == null) {
                                        link = resolveUrl(source.canonicalUrl, value)
                                        rawFields.put("link", value)
                                    }
                                }
                            }
                            "title" -> {
                                title = readElementText(parser).trim()
                                rawFields.put("title", title)
                            }
                            "description", "summary", "content", "encoded" -> {
                                val mediaUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                if (!mediaUrl.isNullOrBlank()) resolveUrl(source.canonicalUrl, mediaUrl)?.let(media::add)
                                val value = readElementText(parser).trim()
                                if (value.isNotEmpty()) body = value
                                rawFields.put(tag, value)
                            }
                            "pubdate", "published", "updated", "date" -> {
                                published = readElementText(parser).trim()
                                rawFields.put(tag, published)
                            }
                            "language" -> {
                                language = readElementText(parser).trim().ifBlank { null }
                                rawFields.put(tag, language)
                            }
                            "enclosure", "thumbnail" -> {
                                val mediaUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                if (!mediaUrl.isNullOrBlank()) resolveUrl(source.canonicalUrl, mediaUrl)?.let(media::add)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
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
                                    rawPayload = rawFields.toString()
                                )
                            }
                        }
                        entryDepth = -1
                        if (records.size >= request.itemLimit) break
                    }
                }
            }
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
            ?: runCatching { java.time.ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_FEED_BYTES = 4 * 1024 * 1024
        private const val USER_AGENT = "ATLAS-OSINT/0.21 (+public-feed-collector)"
    }
}
