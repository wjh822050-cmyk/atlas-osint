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

internal data class CnnNewsItem(
    val title: String,
    val link: String,
    val publishedAt: Long
)

/**
 * CNN's legacy public RSS endpoints are stale, and current CNN terms restrict
 * automated collection from CNN services without permission. This collector
 * therefore uses Google News' publicly available RSS search index restricted
 * to cnn.com. It stores headline metadata, publication time and the index link;
 * it does not crawl CNN pages, copy article text, or bypass access controls.
 */
internal object CnnCollector {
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
        "世界" to "site:cnn.com/world",
        "美国" to "site:cnn.com/us",
        "政治" to "site:cnn.com/politics",
        "商业" to "site:cnn.com/business",
        "市场" to "site:cnn.com/markets",
        "科技" to "site:cnn.com/tech",
        "健康" to "site:cnn.com/health",
        "气候" to "site:cnn.com/climate",
        "科学" to "site:cnn.com/science",
        "调查报道" to "site:cnn.com/specials/investigations",
        "观点" to "site:cnn.com/opinions",
        "视频" to "site:cnn.com/videos",
        "体育" to "site:cnn.com/sport",
        "文化与娱乐" to "site:cnn.com/entertainment",
        "旅游" to "site:cnn.com/travel",
        "天气" to "site:cnn.com/weather",
        "非洲" to "site:cnn.com/world/africa",
        "亚洲" to "site:cnn.com/world/asia",
        "欧洲" to "site:cnn.com/world/europe",
        "中东" to "site:cnn.com/world/middle-east",
        "美洲" to "site:cnn.com/world/americas"
    )

    val sources: List<Pair<String, String>> = buildList {
        languages.forEach { (language, locale) ->
            add("CNN·全站·$language" to buildFeedUrl("site:cnn.com when:24h", locale))
        }
        sections.forEach { (section, query) ->
            add("CNN·$section" to buildFeedUrl("$query when:24h", "en-US"))
        }
    }.distinctBy { it.second }

    private fun buildFeedUrl(query: String, locale: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("%20", "+")
        val language = locale.substringBefore('-')
        val region = locale.substringAfter('-', "US")
        return "https://news.google.com/rss/search?q=$encoded&hl=$locale&gl=$region&ceid=$region:$language"
    }

    fun fetch(sourceName: String, sourceUrl: String): List<CnnNewsItem> {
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
                val results = LinkedHashMap<String, CnnNewsItem>()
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
                                        if (tag == "source") {
                                            fields["source_url"] = parser.getAttributeValue(null, "url").orEmpty()
                                        }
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
                                    val title = rawTitle.replace(Regex("\\s+-\\s+CNN(?:\\s+.*)?$", RegexOption.IGNORE_CASE), "").trim()
                                    val link = normalizeGoogleNewsArticleLink(item["link"].orEmpty())
                                    val publishedAt = parseDate(item["pubdate"].orEmpty())
                                    val isCnn = publisher.contains("CNN", ignoreCase = true)
                                    if (isCnn && title.length in 8..300 && link.isNotBlank() && publishedAt > 0L) {
                                        results[link] = CnnNewsItem(title, link, publishedAt)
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

    /**
     * Google News RSS source.url is the publisher homepage, not the article URL.
     * Use the per-item RSS link so every story opens its own indexed article.
     */
    private fun normalizeGoogleNewsArticleLink(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { Uri.parse(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (host != "news.google.com") return ""
        if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) return ""
        if (!uri.path.orEmpty().startsWith("/rss/articles/") && !uri.path.orEmpty().startsWith("/rss/search")) return ""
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
