package com.atlasosint.app

import android.net.Uri
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class ReutersNewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long
)

/**
 * Reuters does not provide a current unauthenticated public RSS service.
 * Discover public Reuters headlines through Google News RSS site-restricted
 * queries; do not crawl reuters.com directly or bypass its access controls.
 * Items are accepted only when the feed publisher identifies Reuters.
 * The RSS results are headline/link discovery, not a licensed full-text archive.
 */
internal object ReutersCollector {
    private data class FeedSpec(val label: String, val query: String, val locale: String)

    private val languages = listOf(
        "英语" to "en-US",
        "简体中文" to "zh-CN",
        "繁体中文" to "zh-TW",
        "日语" to "ja-JP",
        "德语" to "de-DE",
        "法语" to "fr-FR",
        "西班牙语" to "es-ES",
        "阿拉伯语" to "ar",
        "葡萄牙语" to "pt-BR",
        "俄语" to "ru-RU",
        "韩语" to "ko-KR",
        "意大利语" to "it-IT"
    )

    private val sections = listOf(
        "总览" to "site:reuters.com",
        "世界" to "site:reuters.com/world",
        "美国" to "site:reuters.com/world/us",
        "欧洲" to "site:reuters.com/world/europe",
        "亚太" to "site:reuters.com/world/asia-pacific",
        "中国" to "site:reuters.com/world/china",
        "中东" to "site:reuters.com/world/middle-east",
        "非洲" to "site:reuters.com/world/africa",
        "美洲" to "site:reuters.com/world/americas",
        "商业" to "site:reuters.com/business",
        "市场" to "site:reuters.com/markets",
        "科技" to "site:reuters.com/technology",
        "法律" to "site:reuters.com/legal",
        "调查报道" to "site:reuters.com/investigations",
        "气候与环境" to "site:reuters.com/sustainability",
        "科学" to "site:reuters.com/science",
        "健康" to "site:reuters.com/business/healthcare-pharmaceuticals",
        "体育" to "site:reuters.com/sports",
        "娱乐与文化" to "site:reuters.com/lifestyle",
        "观点与评论" to "site:reuters.com/breakingviews",
        "图片" to "site:reuters.com/pictures",
        "视频" to "site:reuters.com/video"
    )

    val sources: List<Pair<String, String>> = buildList {
        // Broad multilingual discovery covers Reuters pages indexed outside English.
        languages.forEach { (language, locale) ->
            add(
                "路透社·全站·$language" to buildFeedUrl("site:reuters.com when:24h", locale)
            )
        }
        // Section feeds reduce omissions caused by the per-query result ceiling.
        sections.forEach { (section, query) ->
            add("路透社·$section" to buildFeedUrl("$query when:24h", "en-US"))
        }
    }.distinctBy { it.second }

    private fun buildFeedUrl(query: String, locale: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("%20", "+")
        val language = locale.substringBefore('-')
        val region = locale.substringAfter('-', "US")
        return "https://news.google.com/rss/search?q=$encoded&hl=$locale&gl=$region&ceid=$region:$language"
    }

    fun fetch(sourceName: String, sourceUrl: String): List<ReutersNewsItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.30 Android")
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException("$sourceName HTTP $responseCode")
            connection.inputStream.use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val results = LinkedHashMap<String, ReutersNewsItem>()
                var fields: MutableMap<String, String>? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name.lowercase(Locale.ROOT)
                            if (tag == "item") {
                                fields = mutableMapOf()
                            } else if (fields != null) {
                                when (tag) {
                                    "title", "link", "pubdate", "source" -> {
                                        fields[tag] = parser.nextText().trim()
                                    }
                                    "description" -> skipElement(parser)
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.equals("item", ignoreCase = true)) {
                                fields?.let { item ->
                                    val publisher = item["source"].orEmpty().trim()
                                    val rawTitle = item["title"].orEmpty().trim()
                                    val title = rawTitle.replace(Regex("\\s+-\\s+(Reuters|路透社|ロイター|로이터)$", RegexOption.IGNORE_CASE), "").trim()
                                    val link = normalizeGoogleNewsLink(item["link"].orEmpty())
                                    val publishedAt = parseDate(item["pubdate"].orEmpty())
                                    val isReuters = publisher.contains("Reuters", ignoreCase = true) ||
                                        publisher.contains("路透") ||
                                        publisher.contains("ロイター") ||
                                        publisher.contains("로이터")
                                    if (isReuters && title.length in 8..240 && link.isNotBlank() && publishedAt > 0L) {
                                        results[link] = ReutersNewsItem(title, link, "", publishedAt)
                                    }
                                }
                                fields = null
                            }
                        }
                    }
                    event = parser.next()
                }
                return results.values.toList()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun skipElement(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun normalizeGoogleNewsLink(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { Uri.parse(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (host != "news.google.com" && host != "www.news.google.com") return ""
        if (!uri.path.orEmpty().startsWith("/rss/articles/")) return ""
        return uri.buildUpon().scheme("https").build().toString()
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val position = ParsePosition(0)
        val parsed = format.parse(value, position) ?: return 0L
        return if (position.index == value.length) parsed.time else 0L
    }
}
