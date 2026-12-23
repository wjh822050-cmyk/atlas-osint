package com.atlasosint.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.text.SimpleDateFormat
import java.util.Locale

data class FeedItem(
    val id: String,
    val account: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)
data class RefreshResult(val success: Boolean, val added: Int = 0, val message: String = "")

object FeedRepository {
    private const val PREFS = "public_feed"
    private const val ITEMS = "x_timeline_items"
    private const val LEGACY_ITEMS = "sentdefender_items"
    private data class DwFeedSource(val label: String, val url: String)
    private val dwFeeds = listOf(
        DwFeedSource("DW English", "https://rss.dw.com/rdf/rss-en-all"),
        DwFeedSource("DW Deutsch", "https://rss.dw.com/rdf/rss-de-all"),
        DwFeedSource("DW Español", "https://rss.dw.com/rdf/rss-sp-all"),
        DwFeedSource("DW العربية", "https://rss.dw.com/rdf/rss-ar-all"),
        DwFeedSource("DW Русский", "https://rss.dw.com/rdf/rss-ru-all"),
        DwFeedSource("DW فارسی", "https://rss.dw.com/rdf/rss-per-all"),
        DwFeedSource("DW Українська", "https://rss.dw.com/rdf/rss-ukr-all"),
        DwFeedSource("DW 中文", "https://rss.dw.com/rdf/rss-chi-all"),
        DwFeedSource("DW Português (Brasil)", "https://rss.dw.com/rdf/rss-br-all"),
        DwFeedSource("DW Bahasa Indonesia", "https://rss.dw.com/rdf/rss-ind-all"),
        DwFeedSource("DW دری", "https://rss.dw.com/rdf/rss-dar-all"),
        DwFeedSource("DW Português (África)", "https://rss.dw.com/rdf/rss-br-africa")
    )
    private val accounts = listOf("sentdefender", "Osinttechnical")
    private val mirrors = listOf(
        "https://rsshub.ktachibana.party/twitter/user/",
        "https://rss.wudifeixue.com/twitter/user/"
    )
    private val lock = Any()

    fun readSaved(context: Context): List<FeedItem> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(ITEMS, null)
            ?: prefs.getString(LEGACY_ITEMS, "[]")
            ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val account = obj.optString("account").ifBlank { "sentdefender" }
                val savedId = obj.optString("id")
                FeedItem(
                    if (savedId.startsWith("$" + "account:")) savedId else "$" + "account:$" + "savedId",
                    account,
                    obj.optString("title"),
                    obj.optString("link"),
                    obj.optString("description"),
                    obj.optLong("publishedAt")
                )
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): RefreshResult = synchronized(lock) {
        val old = readSaved(context)
        val merged = LinkedHashMap<String, FeedItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        val failures = mutableListOf<String>()
        var xSucceeded = 0

        accounts.forEach { account ->
            var accountItems: List<FeedItem> = emptyList()
            var lastFailure = "没有可用条目"
            for (mirror in mirrors) {
                var connection: HttpURLConnection? = null
                try {
                    val feedUrl = mirror + account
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
                        lastFailure = "${URL(feedUrl).host}: HTTP $code"
                        continue
                    }
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    accountItems = connection.inputStream.use {
                        parser.setInput(it, null)
                        parseFeed(parser, account)
                    }
                    if (accountItems.isNotEmpty()) break
                    lastFailure = "${URL(feedUrl).host}: 订阅源没有可用条目"
                } catch (error: Exception) {
                    lastFailure = "${URL(mirror + account).host}: ${error.message ?: error.javaClass.simpleName}"
                } finally {
                    connection?.disconnect()
                }
            }
            if (accountItems.isEmpty()) {
                failures.add("@$account：$lastFailure")
            } else {
                xSucceeded++
                accountItems.forEach { merged.putIfAbsent(it.id, it) }
            }
        }

        var dwSucceeded = 0
        dwFeeds.forEach { feed ->
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0")
                    setRequestProperty("Accept", "application/rss+xml, application/rdf+xml, application/xml, text/xml")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    failures.add("${feed.label}：HTTP $code")
                } else {
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    val items = connection.inputStream.use {
                        parser.setInput(it, null)
                        parseFeed(parser, feed.label)
                    }
                    if (items.isEmpty()) {
                        failures.add("${feed.label}：RSS 没有解析到文章")
                    } else {
                        dwSucceeded++
                        items.forEach { merged.putIfAbsent(it.id, it) }
                    }
                }
            } catch (error: Exception) {
                failures.add("${feed.label}：${error.message ?: error.javaClass.simpleName}")
            } finally {
                connection?.disconnect()
            }
        }

        val sorted = merged.values.sortedByDescending { it.publishedAt }
        val json = JSONArray()
        sorted.forEach { item ->
            json.put(JSONObject().apply {
                put("id", item.id)
                put("account", item.account)
                put("title", item.title)
                put("link", item.link)
                put("description", item.description)
                put("publishedAt", item.publishedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(ITEMS, json.toString())
            .remove(LEGACY_ITEMS)
            .apply()

        val added = (sorted.size - old.size).coerceAtLeast(0)
        val successfulSources = mutableListOf<String>()
        if (xSucceeded > 0) successfulSources.add("X $xSucceeded/2")
        if (dwSucceeded > 0) successfulSources.add("DW $dwSucceeded/${dwFeeds.size} 种语言")
        val message = when {
            xSucceeded == 2 && dwSucceeded == dwFeeds.size -> "X 两个账号与 DW 全部 ${dwFeeds.size} 种语言均已更新"
            successfulSources.isNotEmpty() -> "部分来源更新成功：${successfulSources.joinToString("、")}；失败：${failures.joinToString("；")}"
            else -> "本次更新失败：${failures.joinToString("；")}。已保留本地内容"
        }
        RefreshResult(successfulSources.isNotEmpty(), added, message)
    }

    private fun parseFeed(parser: XmlPullParser, source: String): List<FeedItem> {
        val items = mutableListOf<FeedItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            if (event == XmlPullParser.START_TAG && (tag == "item" || tag == "entry")) {
                parseItem(parser, source)?.let(items::add)
            }
            event = parser.next()
        }
        return items
    }

    private fun parseItem(parser: XmlPullParser, source: String): FeedItem? {
        var title = ""
        var link = ""
        var description = ""
        var guid = parser.getAttributeValue("http://www.w3.org/1999/02/22-rdf-syntax-ns#", "about").orEmpty()
        var date = ""
        val itemTag = parser.name
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> if (depth == 1) {
                    when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                        "title" -> title = readElementText(parser)
                        "link" -> {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) {
                                link = href
                                skipElement(parser)
                            } else link = readElementText(parser)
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
        val stable = guid.ifBlank { link }.ifBlank { "$title|$timestamp" }
        if (title.isBlank() && link.isBlank()) return null
        return FeedItem("$source:$stable", source, title, link, description, timestamp)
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
