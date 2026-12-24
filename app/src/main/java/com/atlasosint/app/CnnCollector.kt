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
    // CNN's separately published language editions that can be queried by their own domains.
    private val editions = listOf(
        "英语" to ("cnn.com" to "en-US"),
        "西班牙语" to ("cnnespanol.cnn.com" to "es-ES"),
        "阿拉伯语" to ("arabic.cnn.com" to "ar")
    )

    // Section names and paths follow CNN's current public navigation; no guessed investigation path.
    private val sections = listOf(
        "世界" to "world",
        "美国" to "us",
        "政治" to "politics",
        "商业" to "business",
        "市场" to "markets",
        "科技" to "tech",
        "健康" to "health",
        "气候" to "climate",
        "科学" to "science",
        "观点" to "opinion",
        "视频" to "videos",
        "体育" to "sports",
        "文化与娱乐" to "entertainment",
        "风格" to "style",
        "旅游" to "travel",
        "天气" to "weather",
        "非洲" to "world/africa",
        "亚洲" to "world/asia",
        "欧洲" to "world/europe",
        "中东" to "world/middle-east",
        "美洲" to "world/americas"
    )

    val sources: List<Pair<String, String>> = buildList {
        editions.forEach { (language, edition) ->
            val (domain, locale) = edition
            add("CNN·全站·$language" to buildFeedUrl("site:$domain when:24h", locale))
        }
        sections.forEach { (section, path) ->
            add("CNN·$section" to buildFeedUrl("site:cnn.com/$path when:24h", "en-US"))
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
