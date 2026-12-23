package com.atlasosint.app

import android.content.Context
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FeedItem(
    val id: String,
    val source: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)

data class RefreshResult(val success: Boolean, val added: Int = 0, val message: String = "")

/**
 * NTD collection is driven by the stated intelligence requirements, not by
 * the publisher's full catalogue. Only verified public feeds are configured.
 * Refresh is manual; no background or launch-time collection is scheduled.
 */
object FeedRepository {
    private const val PREFS = "atlas_ntd_timeline"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 600

    private data class FeedSource(val name: String, val url: String)

    // Both endpoints were checked as live public feeds on 2026-12-23.
    private val sources = listOf(
        FeedSource(
            "NTD 中文官方频道",
            "https://www.youtube.com/feeds/videos.xml?channel_id=UCdbvc-yJ4JQjNGTgFiJIZNA"
        ),
        FeedSource("NTD English RSS", "https://api.ntd.com/feed")
    )

    private val chineseTerms = listOf(
        "中共", "中国共产党", "习近平", "中南海", "政治局", "中央军委", "解放军",
        "军委", "国防", "军事", "军演", "军机", "军舰", "火箭军", "台海",
        "台湾海峡", "两岸", "台独", "外交部", "外交战略", "对外政策", "制裁",
        "出口管制", "芯片管制", "半导体", "经济风险", "金融风险", "债务",
        "房地产危机", "青年失业", "社会稳定", "维稳", "抗议", "示威", "罢工",
        "群体事件", "公安", "国安", "监控", "审查", "网络封锁", "人权",
        "司法", "法治", "律师", "拘押", "监狱", "西藏", "新疆", "香港",
        "渗透", "间谍", "情报", "网络攻击", "黑客", "跨国镇压", "选举干预",
        "统战", "政治迫害", "强迫劳动", "宗教自由"
    )

    private val englishTerms = listOf(
        "chinese communist party", "ccp", "xi jinping", "beijing leadership",
        "politburo", "people's liberation army", "pla", "taiwan strait",
        "indo-pacific", "cross-strait", "china policy", "china military",
        "china's military", "chinese military", "china sanctions",
        "china export controls", "semiconductor export", "chip controls",
        "china economy", "china debt", "chinese economy", "youth unemployment",
        "social unrest", "human rights in china", "religious freedom in china",
        "transnational repression", "cyber espionage", "chinese hackers",
        "chinese cyber", "china influence operation", "election interference",
        "military exercise", "foreign ministry", "surveillance state",
        "political detention", "national security law", "south china sea",
        "taiwan security", "hong kong security", "xinjiang", "tibet"
    )

    fun readSaved(context: Context): List<FeedItem> {
        return runCatching {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ITEMS, "[]") ?: "[]"
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        FeedItem(
                            id = obj.optString("id"),
                            source = obj.optString("source"),
                            title = obj.optString("title"),
                            link = obj.optString("link"),
                            description = obj.optString("description"),
                            publishedAt = obj.optLong("publishedAt")
                        )
                    )
                }
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): RefreshResult {
        val existing = readSaved(context).associateBy { it.id }.toMutableMap()
        var successfulSources = 0
        val failures = mutableListOf<String>()
        var added = 0

        for (source in sources) {
            try {
                val fetched = fetchSource(source)
                successfulSources++
                for (item in fetched) {
                    if (!isRelevant(item)) continue
                    if (!existing.containsKey(item.id)) added++
                    existing[item.id] = item
                }
            } catch (error: Exception) {
                failures += "${source.name}: ${error.message ?: "读取失败"}"
            }
        }

        if (successfulSources == 0) {
            return RefreshResult(false, message = "所有来源读取失败：${failures.joinToString("；")}")
        }

        val sorted = existing.values
            .sortedByDescending { it.publishedAt }
            .take(MAX_ITEMS)
        save(context, sorted)

        val message = buildString {
            append("已检查 ${successfulSources}/${sources.size} 个来源")
            if (added > 0) append(" · 新增 $added 条符合情报需求的内容")
            else append(" · 本次没有发现新的相关内容")
            if (failures.isNotEmpty()) append(" · 部分来源失败：${failures.joinToString("；")}")
        }
        return RefreshResult(true, added, message)
    }

    private fun fetchSource(source: FeedSource): List<FeedItem> {
        val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.20.0 (Android public RSS reader)")
            setRequestProperty("Accept", "application/atom+xml, application/rss+xml, application/xml, text/xml, */*")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) error("HTTP $status")
            connection.inputStream.use { input ->
                return parseFeed(input, source.name)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFeed(input: java.io.InputStream, sourceName: String): List<FeedItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, "UTF-8")

        val result = mutableListOf<FeedItem>()
        var values: MutableMap<String, String>? = null
        var activeField: String? = null
        val fieldText = StringBuilder()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (tag == "item" || tag == "entry") {
                        values = mutableMapOf()
                        activeField = null
                    } else if (values != null) {
                        if (tag == "link") {
                            val href = parser.getAttributeValue(null, "href")
                            val rel = parser.getAttributeValue(null, "rel")
                            if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                values["link"] = href
                            } else {
                                // RSS 2.0 uses <link>URL</link>; Atom commonly uses href="...".
                                activeField = "link"
                                fieldText.setLength(0)
                            }
                        } else if (tag in setOf(
                                "title", "description", "summary", "content",
                                "published", "pubdate", "updated", "date",
                                "guid", "id", "videoid"
                            )
                        ) {
                            activeField = tag
                            fieldText.setLength(0)
                        }
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (activeField != null) fieldText.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (activeField == tag && values != null) {
                        val value = fieldText.toString().trim()
                        if (value.isNotBlank()) values[tag] = value
                        activeField = null
                    }
                    if ((tag == "item" || tag == "entry") && values != null) {
                        val fields = values
                        val title = fields["title"].orEmpty()
                        val link = fields["link"].orEmpty()
                        val guid = fields["guid"].orEmpty()
                        val atomId = fields["id"].orEmpty()
                        val videoId = fields["videoid"].orEmpty()
                        val description = fields["description"]
                            ?: fields["summary"]
                            ?: fields["content"]
                            ?: ""
                        val published = fields["published"]
                            ?: fields["pubdate"]
                            ?: fields["updated"]
                            ?: fields["date"]
                            ?: ""
                        val stableId = guid.ifBlank { atomId.ifBlank { videoId.ifBlank { link } } }
                        if (title.isNotBlank() && (link.isNotBlank() || stableId.isNotBlank())) {
                            val finalLink = link.ifBlank {
                                if (videoId.isNotBlank()) "https://www.youtube.com/watch?v=$videoId" else stableId
                            }
                            result += FeedItem(
                                id = stableId.ifBlank { finalLink },
                                source = sourceName,
                                title = title,
                                link = finalLink,
                                description = description,
                                publishedAt = parseDate(published)
                            )
                        }
                        values = null
                        activeField = null
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(value)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    private fun isRelevant(item: FeedItem): Boolean {
        val text = (item.title + " " + item.description.take(500)).lowercase(Locale.ROOT)
        if (chineseTerms.any { text.contains(it.lowercase(Locale.ROOT)) }) return true
        return englishTerms.any { text.contains(it) }
    }

    private fun save(context: Context, items: List<FeedItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("source", item.source)
                    .put("title", item.title)
                    .put("link", item.link)
                    .put("description", item.description)
                    .put("publishedAt", item.publishedAt)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, array.toString())
            .apply()
    }
}
