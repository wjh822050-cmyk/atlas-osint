package com.atlasosint.app

import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.LinkedHashMap
import java.util.Locale
import java.util.TimeZone

internal data class CnnNewsItem(
    val title: String,
    val link: String,
    val publishedAt: Long
)

/**
 * CNN's legacy rss.cnn.com feeds are no longer maintained.
 * CNN's site terms protect its articles and media, so this collector does not
 * crawl CNN pages, download article bodies/media, or attempt to bypass access.
 * It consumes Google's public RSS search index restricted to edition.cnn.com,
 * retaining only title, publication timestamp and the Google News article link.
 */
internal object CnnCollector {
    private const val CNN_EDITION = "edition.cnn.com"
    private const val WINDOW = "when:7d"

    private val sections = listOf(
        "国际版·全站" to "",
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
        "文化娱乐" to "entertainment",
        "风格" to "style",
        "旅游" to "travel",
        "天气" to "weather",
        "非洲" to "world/africa",
        "亚洲" to "world/asia",
        "欧洲" to "world/europe",
        "中东" to "world/middle-east",
        "美洲" to "world/americas"
    )

    val sources: List<Pair<String, String>> = sections.map { (label, path) ->
        val siteQuery = if (path.isBlank()) "site:$CNN_EDITION" else "site:$CNN_EDITION/$path"
        "CNN·$label" to buildFeedUrl("$siteQuery $WINDOW")
    }.distinctBy { it.second }

    private fun buildFeedUrl(query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("%20", "+")
        return "https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en"
    }

    fun fetch(sourceName: String, sourceUrl: String): List<CnnNewsItem> {
        val feedUri = try { java.net.URI(sourceUrl) } catch (_: Exception) { return emptyList() }
        if (feedUri.host != "news.google.com" || !feedUri.path.orEmpty().startsWith("/rss/search")) {
            throw java.io.IOException("$sourceName: unrecognized public RSS endpoint")
        }

        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.38 Android")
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
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "item") {
                                fields = mutableMapOf()
                            } else if (fields != null) {
                                when (tag) {
                                    "title", "link", "pubdate" -> fields[tag] = parser.nextText().trim()
                                    "source" -> {
                                        fields["source_url"] = parser.getAttributeValue(null, "url").orEmpty().trim()
                                        fields["source_name"] = parser.nextText().trim()
                                    }
                                    "description" -> skipElement(parser)
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.equals("item", ignoreCase = true)) {
                                fields?.let { item ->
                                    val publisher = item["source_name"].orEmpty()
                                    val sourceUri = try { java.net.URI(item["source_url"].orEmpty()) } catch (_: Exception) { null }
                                    val publisherHost = sourceUri?.host?.lowercase(Locale.ROOT).orEmpty()
                                    val isCnnEdition = publisherHost == CNN_EDITION ||
                                        publisherHost == "www.cnn.com" || publisherHost == "cnn.com"
                                    val title = cleanTitle(item["title"].orEmpty())
                                    val link = normalizeGoogleNewsLink(item["link"].orEmpty())
                                    val publishedAt = parseDate(item["pubdate"].orEmpty())

                                    if (isCnnEdition && publisher.contains("CNN", ignoreCase = true) &&
                                        title.length in 8..300 && link.isNotBlank() && publishedAt > 0L
                                    ) {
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

    private fun cleanTitle(value: String): String {
        return value.replace(Regex("\\s+-\\s+CNN(?:\\s+.*)?$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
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
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (host != "news.google.com" || uri.scheme != "https") return ""
        if (!uri.path.orEmpty().startsWith("/rss/articles/")) return ""
        return uri.toASCIIString()
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "EEE, dd MMM yyyy HH:mm z"
        )
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val position = ParsePosition(0)
            val parsed = format.parse(value, position)
            if (parsed != null && position.index == value.length) return parsed.time
        }
        return 0L
    }
}
