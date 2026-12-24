package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class CentralNewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long
)

internal object CentralNewsCollector {
    // Official CNA section pages selected for public-affairs and strategic relevance.
    val sources = listOf(
        "中央社·國際" to "https://www.cna.com.tw/list/aopl.aspx",
        "中央社·兩岸" to "https://www.cna.com.tw/list/acn.aspx",
        "中央社·政治" to "https://www.cna.com.tw/list/aipl.aspx",
        "中央社·產經" to "https://www.cna.com.tw/list/aie.aspx",
        "中央社·科技" to "https://www.cna.com.tw/list/ait.aspx"
    )

    private val publishedDate = Regex("20\\d{2}/\\d{1,2}/\\d{1,2}\\s+\\d{1,2}:\\d{2}")

    fun fetch(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.29 Android")
        connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException("$sourceName HTTP $responseCode")
            val finalUrl = connection.url.toString()
            connection.inputStream.use { input ->
                val document = Jsoup.parse(input, null, finalUrl)
                val results = LinkedHashMap<String, CentralNewsItem>()
                for (anchor in document.select("a[href]")) {
                    val title = (anchor.text().ifBlank { anchor.attr("title") })
                        .replace(Regex("\\s+"), " ").trim()
                    if (title.length !in 6..180) continue
                    val articleUrl = anchor.absUrl("href").trim()
                    if (!isArticleUrl(articleUrl)) continue

                    val context = generateSequence(anchor as Element?) { it.parent() }
                        .take(6)
                        .firstOrNull { node ->
                            node.text().length <= 2400 && publishedDate.containsMatchIn(node.text())
                        } ?: continue
                    val contextText = context.text().replace(Regex("\\s+"), " ").trim()
                    val dateText = publishedDate.find(contextText)?.value ?: continue
                    val publishedAt = parseDate(dateText)
                    if (publishedAt <= 0L) continue
                    val summary = contextText.replace(title, "").replace(dateText, "")
                        .replace(Regex("\\s+"), " ").trim().take(500)
                    results[articleUrl] = CentralNewsItem(title, articleUrl, summary, publishedAt)
                }
                return results.values.toList()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun isArticleUrl(value: String): Boolean {
        if (value.isBlank()) return false
        val uri = try { java.net.URI(value) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (uri.scheme !in setOf("http", "https")) return false
        if (host != "cna.com.tw" && host != "www.cna.com.tw") return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        return path.startsWith("/news/") && path.endsWith(".aspx")
    }

    private fun parseDate(value: String): Long {
        val format = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("Asia/Taipei")
        }
        return format.parse(value, ParsePosition(0))?.time ?: 0L
    }
}
