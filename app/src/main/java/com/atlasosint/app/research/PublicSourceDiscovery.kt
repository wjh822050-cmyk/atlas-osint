package com.atlasosint.app.research

import android.util.Xml
import com.atlasosint.app.data.CollectedResearchItem
import com.atlasosint.app.data.ResearchQuestion
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Question-driven public discovery via a live RSS search endpoint. Snippets are leads, not verified facts. */
internal object PublicSourceDiscovery {
    private const val FEED_BASE = "https://news.google.com/rss/search?q="
    private const val MAX_QUESTIONS = 6
    private const val MAX_RESULTS_PER_QUESTION = 12

    fun discover(objective: String, questions: List<ResearchQuestion>): List<CollectedResearchItem> {
        val queries = questions.map { it.text.trim() }.filter { it.isNotBlank() }
            .take(MAX_QUESTIONS).ifEmpty { listOf(objective.trim()) }
        val results = linkedMapOf<String, CollectedResearchItem>()
        queries.forEach { query -> fetchQuery(query).forEach { results.putIfAbsent(it.url, it) } }
        return results.values.toList()
    }

    private fun fetchQuery(query: String): List<CollectedResearchItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL(FEED_BASE + encoded + "&hl=en-US&gl=US&ceid=US:en")
        val connection = url.openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.21")
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
        try {
            connection.connect()
            require(connection.responseCode in 200..299) {
                "公开搜索服务返回 HTTP " + connection.responseCode
            }
            connection.inputStream.use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, null)
                val items = mutableListOf<CollectedResearchItem>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && items.size < MAX_RESULTS_PER_QUESTION) {
                    if (event == XmlPullParser.START_TAG && parser.name == "item") {
                        parseItem(parser, query)?.let(items::add)
                    }
                    event = parser.next()
                }
                return items
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseItem(parser: XmlPullParser, query: String): CollectedResearchItem? {
        var title = ""
        var link = ""
        var source = "Google News RSS"
        var published = ""
        var description = ""
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "item") &&
            event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name
                val value = readTagText(parser)
                when (tag) {
                    "title" -> title = value
                    "link" -> link = value
                    "source" -> source = value.ifBlank { source }
                    "pubDate" -> published = value
                    "description" -> description = value.replace(Regex("<[^>]+>"), " ")
                        .replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
                }
            }
            event = parser.eventType
            if (event != XmlPullParser.END_TAG || parser.name != "item") event = parser.next()
        }
        if (title.isBlank() || !link.startsWith("https://")) return null
        return CollectedResearchItem(0, 0, query, title, link, source, published,
            description.take(1200), System.currentTimeMillis())
    }

    private fun readTagText(parser: XmlPullParser): String {
        val depth = parser.depth
        val value = StringBuilder()
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth) &&
            event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) value.append(parser.text)
            event = parser.next()
        }
        return value.toString().trim()
    }
}
