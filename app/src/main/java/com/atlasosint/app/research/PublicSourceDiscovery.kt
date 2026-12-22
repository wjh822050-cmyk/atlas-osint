package com.atlasosint.app.research

import android.util.Xml
import com.atlasosint.app.data.CollectedResearchItem
import com.atlasosint.app.data.ResearchQuestion
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Goal/question-driven RSS discovery. Results are leads, not verified facts. */
internal object PublicSourceDiscovery {
    private const val MAX_QUESTIONS = 6
    private const val MAX_RESULTS_PER_QUERY = 12
    private const val CONNECT_TIMEOUT_MS = 12000
    private const val READ_TIMEOUT_MS = 15000

    internal fun feedUrls(query: String): List<Pair<String, String>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return listOf(
            "Google News（中文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=zh-CN&gl=CN&ceid=CN:zh-Hans",
            "Google News（英文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=en-US&gl=US&ceid=US:en",
            "Bing News RSS" to "https://www.bing.com/news/search?q=" + encoded + "&format=rss"
        )
    }

    fun discover(objective: String, questions: List<ResearchQuestion>): List<CollectedResearchItem> {
        val queries = questions.map { it.text.trim() }.filter { it.isNotBlank() }
            .distinct().take(MAX_QUESTIONS).ifEmpty { listOf(objective.trim()) }
        require(queries.any { it.isNotBlank() }) { "调查目标和研究问题均为空，无法发现公开资料" }

        val results = linkedMapOf<String, CollectedResearchItem>()
        val failures = mutableListOf<String>()
        var successfulFeeds = 0

        queries.forEach { query ->
            feedUrls(query).forEach { (sourceName, feedUrl) ->
                try {
                    val items = fetchFeed(feedUrl, query, sourceName)
                    successfulFeeds++
                    items.forEach { results.putIfAbsent(it.url, it) }
                } catch (error: Exception) {
                    failures += sourceName + "：" + (error.message ?: error.javaClass.simpleName)
                }
            }
        }

        if (successfulFeeds == 0) {
            throw IllegalStateException(
                "所有公开搜索入口均连接失败：" + failures.distinct().take(3).joinToString("；")
            )
        }
        return results.values.toList()
    }

    private fun fetchFeed(feedUrl: String, query: String, sourceName: String): List<CollectedResearchItem> {
        val connection = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 ATLAS-OSINT/0.22")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
        }
        try {
            val status = connection.responseCode
            require(status in 200..299) { sourceName + " 返回 HTTP " + status }
            require(connection.contentType?.contains("html", ignoreCase = true) != true) {
                sourceName + " 返回了网页而不是 RSS/XML"
            }
            connection.inputStream.use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, null)
                val items = mutableListOf<CollectedResearchItem>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && items.size < MAX_RESULTS_PER_QUERY) {
                    if (event == XmlPullParser.START_TAG && parser.name.equals("item", ignoreCase = true)) {
                        parseItem(parser, query, sourceName)?.let(items::add)
                    }
                    event = parser.next()
                }
                return items
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseItem(parser: XmlPullParser, query: String, fallbackSource: String): CollectedResearchItem? {
        var title = ""
        var link = ""
        var source = fallbackSource
        var published = ""
        var description = ""

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name.equals("item", ignoreCase = true)) &&
            event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name.substringAfter(':').lowercase()
                val value = readElementText(parser)
                when (tag) {
                    "title" -> title = value
                    "link" -> link = value
                    "source", "creator" -> if (value.isNotBlank()) source = value
                    "pubdate", "published", "updated" -> published = value
                    "description", "summary", "encoded" -> description = value
                }
            }
            event = parser.eventType
            if (event != XmlPullParser.END_TAG || !parser.name.equals("item", ignoreCase = true)) {
                event = parser.next()
            }
        }

        val cleanUrl = link.trim()
        if (title.isBlank() || !(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) return null
        val cleanSummary = description.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
        return CollectedResearchItem(
            id = 0, taskId = 0, researchQuestion = query, title = title.trim(),
            url = cleanUrl, source = source, publishedAt = published,
            summary = cleanSummary.take(1200), collectedAt = System.currentTimeMillis()
        )
    }

    private fun readElementText(parser: XmlPullParser): String {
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
