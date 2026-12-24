package com.atlasosint.app

import android.net.Uri
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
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
 * Reuters stopped maintaining its old public RSS endpoints. These feeds use
 * Google News RSS queries restricted to reuters.com, with the publisher field
 * checked before an item is accepted. Links remain clickable Google News
 * redirects to the original Reuters article.
 */
internal object ReutersCollector {
    val sources = listOf(
        "路透社·世界" to "https://news.google.com/rss/search?q=site%3Areuters.com%2Fworld+when%3A24h&hl=en-US&gl=US&ceid=US%3Aen",
        "路透社·商业" to "https://news.google.com/rss/search?q=site%3Areuters.com%2Fbusiness+when%3A24h&hl=en-US&gl=US&ceid=US%3Aen",
        "路透社·市场" to "https://news.google.com/rss/search?q=site%3Areuters.com%2Fmarkets+when%3A24h&hl=en-US&gl=US&ceid=US%3Aen",
        "路透社·科技" to "https://news.google.com/rss/search?q=site%3Areuters.com%2Ftechnology+when%3A24h&hl=en-US&gl=US&ceid=US%3Aen",
        "路透社·法律" to "https://news.google.com/rss/search?q=site%3Areuters.com%2Flegal+when%3A24h&hl=en-US&gl=US&ceid=US%3Aen"
    )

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
                                    val title = rawTitle.replace(Regex("\\s+-\\s+Reuters$"), "").trim()
                                    val link = normalizeGoogleNewsLink(item["link"].orEmpty())
                                    val publishedAt = parseDate(item["pubdate"].orEmpty())
                                    if (publisher.equals("Reuters", ignoreCase = true) &&
                                        title.length in 8..240 &&
                                        link.isNotBlank() &&
                                        publishedAt > 0L
                                    ) {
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
