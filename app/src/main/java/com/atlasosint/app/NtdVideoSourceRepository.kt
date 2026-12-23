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
import java.util.concurrent.Executors

/** Verified NTD YouTube channels. YouTube Atom feeds expose recent uploads, not a full archive. */
object NtdVideoSourceRepository {
    private data class Channel(val id: String, val label: String)
    private val channels = listOf(
        Channel("UC8Ioh4atNDO5a0Vy2qFmauQ", "NTD · YouTube"),
        Channel("UCjz-4y6ts-VF2KSQX-jsnVg", "NTD News · YouTube"),
        Channel("UCdbvc-yJ4JQjNGTgFiJIZNA", "新唐人電視台 · YouTube"),
        Channel("UCi4AGjvmSMB9Nn6oyFPYPeQ", "新唐人亞太台 · YouTube")
    )
    private const val PREFS = "ntd_video_archive"
    private const val ITEMS = "items"
    private val lock = Any()

    fun readSaved(context: Context): List<FeedItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                FeedItem(o.optString("id"), o.optString("account"), o.optString("title"),
                    o.optString("link"), o.optString("description"), o.optLong("publishedAt"))
                    .takeIf { NtdIntelligenceScope.isRelevant(it.title, it.description) }
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): RefreshResult = synchronized(lock) {
        val old = readSaved(context)
        val merged = LinkedHashMap<String, FeedItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        val pool = Executors.newFixedThreadPool(channels.size)
        val results = try {
            channels.map { channel ->
                pool.submit<Pair<Channel, List<FeedItem>>> { channel to fetch(
                    "https://www.youtube.com/feeds/videos.xml?channel_id=" + channel.id, channel
                ) }
            }.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
        var successful = 0
        val failures = mutableListOf<String>()
        results.forEach { (channel, items) ->
            if (items.isEmpty()) failures += channel.label else {
                successful++
                items.forEach { merged.putIfAbsent(it.id, it) }
            }
        }
        val sorted = merged.values.sortedByDescending { it.publishedAt }.take(10000)
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("account", item.account); put("title", item.title)
                put("link", item.link); put("description", item.description); put("publishedAt", item.publishedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ITEMS, array.toString()).apply()
        val added = (sorted.size - old.size).coerceAtLeast(0)
        val message = when {
            successful == channels.size -> "NTD YouTube：$successful/${channels.size} 个官方频道已更新"
            successful > 0 -> "NTD YouTube：$successful/${channels.size} 个频道已更新；未响应：${failures.joinToString("、")}"
            else -> "NTD YouTube 本次未取得新条目；保留本地内容"
        }
        RefreshResult(successful > 0, added, message)
    }

    private fun fetch(url: String, channel: Channel): List<FeedItem> {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 6000; readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ATLAS-OSINT/0.22.0 (public-source-collector)")
                setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml")
            }
            if (connection.responseCode !in 200..299) return emptyList()
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(connection.inputStream, null)
            val result = mutableListOf<FeedItem>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "entry") {
                    parseEntry(parser, channel)?.takeIf { NtdIntelligenceScope.isRelevant(it.title, it.description) }?.let(result::add)
                }
                event = parser.next()
            }
            result
        } catch (_: Exception) { emptyList() } finally { connection?.disconnect() }
    }

    private fun parseEntry(parser: XmlPullParser, channel: Channel): FeedItem? {
        var title = ""; var videoId = ""; var link = ""; var description = ""; var date = ""
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> if (depth == 1) {
                    when (parser.name.substringAfter(':').lowercase()) {
                        "title" -> title = readText(parser)
                        "videoid" -> videoId = readText(parser)
                        "id" -> if (videoId.isBlank()) videoId = readText(parser) else skip(parser)
                        "link" -> {
                            link = parser.getAttributeValue(null, "href").orEmpty()
                            if (link.isBlank()) link = readText(parser) else skip(parser)
                        }
                        "published", "updated" -> date = readText(parser)
                        "summary", "description" -> description = readText(parser)
                        else -> skip(parser)
                    }
                } else depth++
                XmlPullParser.END_TAG -> depth--
            }
        }
        if (title.isBlank() || link.isBlank()) return null
        val timestamp = runCatching { Instant.parse(date).toEpochMilli() }.getOrElse {
            runCatching { OffsetDateTime.parse(date).toInstant().toEpochMilli() }.getOrDefault(0L)
        }
        val stable = videoId.ifBlank { link.substringAfterLast("v=") }
        return FeedItem("ntd:youtube:${channel.id}:$stable", channel.label, title, link, description, timestamp)
    }

    private fun readText(parser: XmlPullParser): String {
        val out = StringBuilder(); var depth = 1
        while (depth > 0) when (parser.nextToken()) {
            XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> out.append(parser.text.orEmpty())
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
        return out.toString().trim()
    }

    private fun skip(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) when (parser.next()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
        }
    }
}
