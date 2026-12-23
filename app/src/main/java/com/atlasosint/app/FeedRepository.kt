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
                    if (savedId.startsWith("$"+"account:")) savedId else "$"+"account:$"+"savedId",
                    account,
                    obj.optString("title"),
                    obj.optString("link"),
                    obj.optString("description"),
                    obj.optLong("publishedAt")
                )
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList()) + NtdPublicSourceRepository.readSaved(context) + NtdVideoSourceRepository.readSaved(context)
    }

    fun refresh(context: Context): RefreshResult = synchronized(lock) {
        val previousCount = readSaved(context).size
        val ntdResult = runCatching { NtdPublicSourceRepository.refresh(context) }
            .getOrElse { RefreshResult(false, message = "NTD 采集异常：" + (it.message ?: "未知错误")) }
        val videoResult = runCatching { NtdVideoSourceRepository.refresh(context) }
            .getOrElse { RefreshResult(false, message = "NTD 视频采集异常：" + (it.message ?: "未知错误")) }
        val old = readSaved(context)
        val merged = LinkedHashMap<String, FeedItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        val failures = mutableListOf<String>()
        var succeeded = 0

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
                succeeded++
                accountItems.forEach { merged.putIfAbsent(it.id, it) }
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

        val added = (sorted.size - previousCount).coerceAtLeast(0)
        val message = when {
            succeeded == accounts.size -> "两个 X 账号均已更新"
            succeeded > 0 -> "X 部分更新成功；失败：${failures.joinToString("；")}"
            else -> "X 更新失败：${failures.joinToString("；")}。已保留本地内容"
        }
        RefreshResult(succeeded > 0 || ntdResult.success || videoResult.success, added + ntdResult.added + videoResult.added,
            "${ntdResult.message}；${videoResult.message}；${message}")
    }

    private fun parseFeed(parser: XmlPullParser, account: String): List<FeedItem> {
        val items = mutableListOf<FeedItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "entry")) {
                parseItem(parser, account)?.let(items::add)
            }
            event = parser.next()
        }
        return items
    }

    private fun parseItem(parser: XmlPullParser, account: String): FeedItem? {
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
                    when (parser.name.lowercase(Locale.ROOT)) {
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
        return FeedItem("$account:$stable", account, title, link, description, timestamp)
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
