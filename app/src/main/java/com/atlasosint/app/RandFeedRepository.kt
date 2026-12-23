package com.atlasosint.app

import android.content.Context
import android.text.Html
import android.text.Spanned
import android.text.style.URLSpan
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Locale

data class RandItem(
    val id: String,
    val language: String,
    val section: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)

data class RandRefreshResult(
    val success: Boolean,
    val added: Int,
    val sourcesSucceeded: Int,
    val sourcesFailed: Int,
    val message: String
)

object RandFeedRepository {
    private const val PREFS = "rand_public_feed"
    private const val ITEMS = "rand_items"
    private const val BASE = "https://www.rand.org"

    private data class Source(
        val language: String,
        val section: String,
        val url: String,
        val html: Boolean = false
    )

    // English feeds cover RAND's new publications, articles, commentary, press releases and podcast.
    // Chinese and Arabic pages are official translated-content catalogues; these pages are HTML, not RSS.
    private val sources = listOf(
        Source("English", "All new publications", "$BASE/pubs/new.xml"),
        Source("English", "Articles", "$BASE/pubs/articles.xml"),
        Source("English", "Commentary", "$BASE/pubs/commentary.xml"),
        Source("English", "News releases", "$BASE/news/press.xml"),
        Source("English", "Policy Minded podcast", "https://rss.libsyn.com/shows/131994/destinations/874184.xml"),
        Source("English", "Events", "$BASE/events.html", true),
        Source("English", "Multimedia", "$BASE/multimedia.html", true),
        Source("中文", "中文出版物", "$BASE/zh-hans/publications.html", true),
        Source("中文", "中文新闻", "$BASE/zh-hans/news.html", true),
        Source("中文", "中文公告与研究动态", "$BASE/zh-hans/news/2021-fall.html", true),
        Source("العربية", "الأبحاث", "$BASE/ar/publications.html", true),
        Source("العربية", "التعليم", "$BASE/ar/publications/education.html", true),
        Source("العربية", "الصحة", "$BASE/ar/publications/health.html", true),
        Source("العربية", "الاقتصاد", "$BASE/ar/publications/economics.html", true),
        Source("العربية", "سوريا", "$BASE/ar/publications/syria.html", true),
        Source("العربية", "العراق", "$BASE/ar/publications/iraq.html", true),
        Source("العربية", "داعش", "$BASE/ar/publications/isis.html", true),
        Source("العربية", "إيران", "$BASE/ar/publications/iran.html", true),
        Source("العربية", "اللجوء والهجرة", "$BASE/ar/publications/refugees-migration.html", true),
        Source("العربية", "إسرائيل وفلسطين", "$BASE/ar/publications/israel-palestine.html", true),
        Source("العربية", "السياسة والأمن", "$BASE/ar/publications/politics-security.html", true),
        Source("العربية", "الشباب", "$BASE/ar/publications/youth.html", true),
        Source("العربية", "الثقافة والفنون", "$BASE/ar/publications/arts-culture.html", true),
        Source("العربية", "الديموغرافيا", "$BASE/ar/publications/demographics.html", true),
        Source("العربية", "الأمن العالمي", "$BASE/ar/publications/global-security.html", true),
        Source("العربية", "التكنولوجيا", "$BASE/ar/publications/technology.html", true),
        Source("العربية", "الوسائط المتعددة", "$BASE/ar/multimedia.html", true)
    )

    private val lock = Any()

    fun readSaved(context: Context): List<RandItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                RandItem(
                    item.optString("id"), item.optString("language"), item.optString("section"),
                    item.optString("title"), item.optString("link"), item.optString("description"),
                    item.optLong("publishedAt")
                )
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): RandRefreshResult = synchronized(lock) {
        val existing = readSaved(context)
        val merged = LinkedHashMap<String, RandItem>()
        existing.forEach { merged.putIfAbsent(it.id, it) }
        var succeeded = 0
        val failures = mutableListOf<String>()

        sources.forEach { source ->
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9000
                    readTimeout = 14000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0")
                    setRequestProperty("Accept", if (source.html) "text/html,application/xhtml+xml" else
                        "application/rss+xml, application/atom+xml, application/xml, text/xml")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    failures += "${source.section}: HTTP $code"
                } else {
                    val parsed = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        val body = reader.readText()
                        if (source.html) parseHtml(body, source) else parseXml(body, source)
                    }
                    if (parsed.isEmpty()) failures += "${source.section}: empty"
                    else {
                        succeeded++
                        parsed.forEach { merged.putIfAbsent(it.id, it) }
                    }
                }
            } catch (error: Exception) {
                failures += "${source.section}: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                connection?.disconnect()
            }
        }

        // Bound local storage while retaining a substantial history across all RAND channels.
        val sorted = merged.values.sortedByDescending { it.publishedAt }.take(6000)
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("language", item.language); put("section", item.section)
                put("title", item.title); put("link", item.link); put("description", item.description)
                put("publishedAt", item.publishedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(ITEMS, array.toString()).apply()

        val added = (sorted.count { item -> existing.none { it.id == item.id } }).coerceAtLeast(0)
        val failed = sources.size - succeeded
        val message = when {
            failed == 0 -> "RAND 全部来源更新成功"
            succeeded > 0 -> "RAND 部分来源更新成功"
            else -> "RAND 本次更新失败，已保留本地资料"
        }
        RandRefreshResult(succeeded > 0, added, succeeded, failed, message)
    }

    private fun parseXml(xml: String, source: Source): List<RandItem> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(xml.reader())
        val result = mutableListOf<RandItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "entry")) {
                parseXmlItem(parser, source)?.let(result::add)
            }
            event = parser.next()
        }
        return result
    }

    private fun parseXmlItem(parser: XmlPullParser, source: Source): RandItem? {
        var title = ""
        var link = ""
        var description = ""
        var guid = ""
        var date = ""
        val itemTag = parser.name
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> if (depth == 1) {
                    when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                        "title" -> title = readText(parser)
                        "link" -> {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) { link = href; skip(parser) } else link = readText(parser)
                        }
                        "guid", "id" -> guid = readText(parser)
                        "description", "summary", "content", "encoded" -> {
                            val value = readText(parser)
                            if (value.isNotBlank()) description = value
                        }
                        "pubdate", "published", "updated", "date" -> date = readText(parser)
                        else -> skip(parser)
                    }
                } else depth++
                XmlPullParser.END_TAG -> {
                    depth--
                    if (depth == 0 && parser.name == itemTag) break
                }
            }
        }
        if (title.isBlank() && link.isBlank()) return null
        val normalized = normalizeLink(link.ifBlank { guid }) ?: return null
        return RandItem(normalized, source.language, source.section, title, normalized, description, parseDate(date))
    }

    private fun parseHtml(html: String, source: Source): List<RandItem> {
        val spanned = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)
        val result = mutableListOf<RandItem>()
        val spans = (spanned as? Spanned)?.getSpans(0, spanned.length, URLSpan::class.java) ?: return result
        spans.forEach { span ->
            val start = (spanned as Spanned).getSpanStart(span)
            val end = (spanned as Spanned).getSpanEnd(span)
            if (start < 0 || end <= start) return@forEach
            val title = spanned.subSequence(start, end).toString().trim()
            val link = normalizeLink(span.url) ?: return@forEach
            if (title.length < 5 || !isPublicContentLink(link)) return@forEach
            result.add(RandItem(link, source.language, source.section, title, link, "", 0L))
        }
        return result.distinctBy { it.id }
    }

    private fun isPublicContentLink(link: String): Boolean {
        val path = runCatching { URL(link).path.lowercase(Locale.ROOT) }.getOrDefault("")
        return path.startsWith("/pubs/") || path.startsWith("/news/") ||
            path.startsWith("/events/") || path.startsWith("/multimedia/") ||
            path.startsWith("/ar/publications/") || path.startsWith("/ar/multimedia/") ||
            path.startsWith("/zh-hans/publications/") || path.startsWith("/zh-hans/news/") ||
            path.startsWith("/content/dam/rand/pubs/")
    }

    private fun normalizeLink(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return null
        val absolute = when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            trimmed.startsWith("/") -> BASE + trimmed
            else -> return null
        }
        return absolute.substringBefore('#')
    }

    private fun readText(parser: XmlPullParser): String {
        val value = StringBuilder()
        var depth = 1
        while (depth > 0) when (parser.nextToken()) {
            XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> value.append(parser.text ?: "")
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
        return value.toString().trim()
    }

    private fun skip(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) when (parser.next()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        try { return Instant.parse(value).toEpochMilli() } catch (_: DateTimeParseException) {}
        try { return OffsetDateTime.parse(value).toInstant().toEpochMilli() } catch (_: DateTimeParseException) {}
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss z", "yyyy-MM-dd HH:mm:ss")) {
            try { return SimpleDateFormat(pattern, Locale.US).parse(value)?.time ?: continue } catch (_: Exception) {}
        }
        return 0L
    }
}
