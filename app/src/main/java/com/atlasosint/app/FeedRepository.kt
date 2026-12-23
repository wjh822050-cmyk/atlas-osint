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

data class FeedAccount(val handle: String, val displayName: String = "@$handle") {
    val storageKey: String get() = "${handle.lowercase(Locale.ROOT)}_items"
    val feedUrls: List<String> get() = listOf(
        "https://rsshub.ktachibana.party/twitter/user/$handle",
        "https://rss.wudifeixue.com/twitter/user/$handle"
    )
}

data class FeedItem(
    val id: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long,
    val account: String
)

data class RefreshResult(val success: Boolean, val added: Int = 0, val message: String = "")

object FeedRepository {
    private const val PREFS = "public_feed"
    val accounts = listOf(FeedAccount("sentdefender"), FeedAccount("Osinttechnical"))
    private val lock = Any()

    fun readSaved(context: Context, account: FeedAccount): List<FeedItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(account.storageKey, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                FeedItem(
                    obj.optString("id"), obj.optString("title"), obj.optString("link"),
                    obj.optString("description"), obj.optLong("publishedAt"), account.handle
                )
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun readAllSaved(context: Context): List<FeedItem> =
        accounts.flatMap { readSaved(context, it) }.sortedByDescending { it.publishedAt }

    fun refreshAll(context: Context): List<Pair<FeedAccount, RefreshResult>> =
        accounts.map { account -> account to refresh(context, account) }

    fun refresh(context: Context, account: FeedAccount): RefreshResult = synchronized(lock) {
        val failures = mutableListOf<String>()
        for (feedUrl in account.feedUrls) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 18000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0")
                    setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    failures.add("${URL(feedUrl).host}: HTTP $code")
                    continue
                }
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                val fresh = connection.inputStream.use { parser.setInput(it, null); parseFeed(parser, account.handle) }
                if (fresh.isEmpty()) {
                    failures.add("${URL(feedUrl).host}: 订阅源没有可用条目")
                    continue
                }
                val old = readSaved(context, account)
                val merged = LinkedHashMap<String, FeedItem>()
                (old + fresh).forEach { item -> merged.putIfAbsent(item.id, item) }
                val sorted = merged.values.sortedByDescending { it.publishedAt }
                val json = JSONArray()
                sorted.forEach { item ->
                    json.put(JSONObject().apply {
                        put("id", item.id); put("title", item.title); put("link", item.link)
                        put("description", item.description); put("publishedAt", item.publishedAt)
                    })
                }
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(account.storageKey, json.toString()).apply()
                return@synchronized RefreshResult(true, added = (sorted.size - old.size).coerceAtLeast(0))
            } catch (error: Exception) {
                failures.add("${URL(feedUrl).host}: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                connection?.disconnect()
            }
        }
        RefreshResult(false, message = "所有公开订阅源均不可用（${failures.joinToString("；")}）。已保留本地内容。")
    }

    private fun parseFeed(parser: XmlPullParser, account: String): List<FeedItem> {
        val items = mutableListOf<FeedItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "entry"))
                parseItem(parser, account)?.let(items::add)
            event = parser.next()
        }
        return items
    }

    private fun parseItem(parser: XmlPullParser, account: String): FeedItem? {
        var title = ""; var link = ""; var description = ""; var guid = ""; var date = ""
        val itemTag = parser.name
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> if (depth == 1) {
                    when (parser.name.lowercase(Locale.ROOT)) {
                        "title" -> title = readElementText(parser)
                        "link" -> {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) { link = href; skipElement(parser) }
                            else link = readElementText(parser)
                        }
                        "guid", "id" -> guid = readElementText(parser)
                        "description", "summary", "content", "encoded" -> {
                            val value = readElementText(parser)
                            if (value.isNotBlank()) description = value
                        }
                        "pubdate", "published", "updated", "date" -> date = readElementText(parser)
                        else -> skipElement(parser)
                    }
                } else depth++
                XmlPullParser.END_TAG -> {
                    depth--
                    if (depth == 0 && parser.name != itemTag) break
                }
            }
        }
        val timestamp = parseDate(date)
        val stableId = guid.ifBlank { link }.ifBlank { "$title|$timestamp" }
        if (title.isBlank() && link.isBlank()) return null
        return FeedItem(stableId, title, link, description, timestamp, account)
    }

    private fun readElementText(parser: XmlPullParser): String {
        val builder = StringBuilder()
        var depth = 1
        while (depth > 0) when (parser.nextToken()) {
            XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> builder.append(parser.text ?: "")
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
        return builder.toString().trim()
    }

    private fun skipElement(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) when (parser.next()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        try { return Instant.parse(value).toEpochMilli() } catch (_: DateTimeParseException) { }
        try { return OffsetDateTime.parse(value).toInstant().toEpochMilli() } catch (_: DateTimeParseException) { }
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss z", "yyyy-MM-dd HH:mm:ss")) {
            try { return SimpleDateFormat(pattern, Locale.US).parse(value)?.time ?: continue } catch (_: Exception) { }
        }
        return 0L
    }
}
