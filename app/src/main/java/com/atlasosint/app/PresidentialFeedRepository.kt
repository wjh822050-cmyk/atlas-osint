package com.atlasosint.app

import android.content.Context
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

data class PresidentialItem(
    val id: String,
    val language: String,
    val section: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)

data class PresidentialRefreshResult(
    val success: Boolean,
    val added: Int,
    val feedsSucceeded: Int,
    val feedsFailed: Int,
    val message: String
)

object PresidentialFeedRepository {
    private const val PREFS = "presidential_public_feed"
    private const val ITEMS = "ukraine_presidency_items"
    private const val BASE = "https://www.president.gov.ua"
    private data class Source(val language: String, val label: String, val path: String)

    // The official site currently exposes Ukrainian and English. Do not invent a Russian feed.
    private val sources = listOf(
        Source("Українська", "Усі новини", "/rss/news/all.rss"),
        Source("Українська", "Останні новини", "/rss/news/last.rss"),
        Source("Українська", "Офіс Президента", "/rss/news/administration.rss"),
        Source("Українська", "Промови та звернення", "/rss/news/speeches.rss"),
        Source("Українська", "Вітання", "/rss/news/greetings.rss"),
        Source("Українська", "Дружина Президента", "/rss/news/wife.rss"),
        Source("Українська", "Документи", "/rss/documents/all.rss"),
        Source("Українська", "Відео", "/rss/videos/all.rss"),
        Source("Українська", "Фотогалереї", "/rss/photos/all.rss"),
        Source("English", "All news", "/en/rss/news/all.rss"),
        Source("English", "Current events", "/en/rss/news/last.rss"),
        Source("English", "Presidential Office", "/en/rss/news/administration.rss"),
        Source("English", "Speeches", "/en/rss/news/speeches.rss"),
        Source("English", "Congratulations", "/en/rss/news/greetings.rss"),
        Source("English", "President's wife", "/en/rss/news/wife.rss"),
        Source("English", "Documents", "/en/rss/documents/all.rss"),
        Source("English", "Videos", "/en/rss/videos/all.rss"),
        Source("English", "Galleries", "/en/rss/photos/all.rss")
    )
    private val lock = Any()

    fun readSaved(context: Context): List<PresidentialItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                PresidentialItem(
                    item.optString("id"), item.optString("language"), item.optString("section"),
                    item.optString("title"), item.optString("link"), item.optString("description"),
                    item.optLong("publishedAt")
                )
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): PresidentialRefreshResult = synchronized(lock) {
        val existing = readSaved(context)
        val merged = LinkedHashMap<String, PresidentialItem>()
        existing.forEach { merged.putIfAbsent(it.id, it) }
        var succeeded = 0
        val failures = mutableListOf<String>()

        sources.forEach { source ->
            var connection: HttpURLConnection? = null
            try {
                val url = URL(BASE + source.path)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 9000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0")
                    setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    failures += "${source.language}/${source.label}: HTTP $code"
                } else {
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    val parsed = connection.inputStream.use {
                        parser.setInput(it, null)
                        parseFeed(parser, source)
                    }
                    if (parsed.isEmpty()) failures += "${source.language}/${source.label}: empty feed"
                    else {
                        succeeded++
                        parsed.forEach { item -> merged.putIfAbsent(item.id, item) }
                    }
                }
            } catch (error: Exception) {
                failures += "${source.language}/${source.label}: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                connection?.disconnect()
            }
        }

        val sorted = merged.values.sortedByDescending { it.publishedAt }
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

        val added = (sorted.size - existing.size).coerceAtLeast(0)
        val failed = sources.size - succeeded
        val message = when {
            failed == 0 -> "乌克兰总统府双语全部订阅源更新成功"
            succeeded > 0 -> "部分更新成功；失败 $failed 个订阅源"
            else -> "本次更新失败，已保留本地资料"
        }
        PresidentialRefreshResult(succeeded > 0, added, succeeded, failed, message)
    }

    private fun parseFeed(parser: XmlPullParser, source: Source): List<PresidentialItem> {
        val result = mutableListOf<PresidentialItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "entry")) {
                parseItem(parser, source)?.let(result::add)
            }
            event = parser.next()
        }
        return result
    }

    private fun parseItem(parser: XmlPullParser, source: Source): PresidentialItem? {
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
        val timestamp = parseDate(date)
        val canonical = link.ifBlank { guid }.ifBlank { "$title|$timestamp" }
        val normalizedLink = when {
            link.startsWith("http://") || link.startsWith("https://") -> link
            link.startsWith("/") -> BASE + link
            else -> link
        }
        return PresidentialItem(
            canonical, source.language, source.label, title, normalizedLink, description, timestamp
        )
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
