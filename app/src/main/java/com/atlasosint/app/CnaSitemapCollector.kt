package com.atlasosint.app

import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Reads CNA's official Google News sitemap and only the HTML head of each first-party article URL.
 * Article bodies, images, audio and video are not downloaded or parsed.
 */
internal object CnaSitemapCollector {
    private const val WORKERS = 6
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 8000
    private const val MAX_HEAD_CHARS = 96 * 1024

    fun fetch(sourceName: String, sitemapUrl: String): List<CentralNewsItem> {
        val articleUrls = fetchSitemapUrls(sourceName, sitemapUrl)
        if (articleUrls.isEmpty()) return emptyList()
        val executor = Executors.newFixedThreadPool(WORKERS)
        try {
            val futures = executor.invokeAll(articleUrls.map { articleUrl ->
                Callable { fetchArticleHead(articleUrl) }
            })
            val results = ArrayList<CentralNewsItem>(articleUrls.size)
            futures.forEach { future ->
                try { future.get()?.let(results::add) } catch (_: Exception) { }
            }
            return results.distinctBy { it.link }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun fetchSitemapUrls(sourceName: String, sitemapUrl: String): List<String> {
        val connection = URL(sitemapUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.35 Android")
        connection.setRequestProperty("Accept", "application/xml, text/xml, */*")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("$sourceName HTTP $code")
            connection.inputStream.use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val urls = LinkedHashSet<String>()
                var insideUrl = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                            "url" -> insideUrl = true
                            "loc" -> if (insideUrl) {
                                normalizeSitemapArticleUrl(parser.nextText().trim())
                                    .takeIf { it.isNotBlank() }?.let(urls::add)
                            }
                        }
                        XmlPullParser.END_TAG -> if (parser.name.substringAfter(':').equals("url", true)) insideUrl = false
                    }
                    event = parser.next()
                }
                return urls.toList()
            }
        } finally {
            connection.disconnect()
        }
    }

    internal fun normalizeSitemapArticleUrl(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (uri.scheme !in setOf("http", "https")) return ""
        if (host != "cna.com.tw" && host != "www.cna.com.tw" && !host.endsWith(".cna.com.tw")) return ""
        val path = uri.path.orEmpty()
        if (!(path.startsWith("/news/") || path.startsWith("/newsworld/article/") || path.startsWith("/culture/article/"))) return ""
        return "https://$host$path"
    }

    private fun fetchArticleHead(articleUrl: String): CentralNewsItem? {
        val connection = URL(articleUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.35 Android")
        connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
        connection.setRequestProperty("Accept-Encoding", "identity")
        try {
            if (connection.responseCode !in 200..299) return null
            val headHtml = InputStreamReader(connection.inputStream, StandardCharsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                val head = StringBuilder()
                while (head.length < MAX_HEAD_CHARS) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    head.append(buffer, 0, count)
                    val end = head.toString().lowercase(Locale.ROOT).indexOf("</head>")
                    if (end >= 0) {
                        head.setLength(end + "</head>".length)
                        break
                    }
                }
                head.toString()
            }
            if (headHtml.isBlank()) return null
            val finalUrl = connection.url.toString()
            val document = Jsoup.parse(headHtml, finalUrl)
            val titleValue = document.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
                .ifBlank { document.selectFirst("meta[name=twitter:title]")?.attr("content").orEmpty() }
                .ifBlank { document.title() }
            val title = titleValue.substringBefore(" | 中央社 CNA")
                .replace(Regex("\\s+"), " ").trim()
            if (title.length !in 3..260) return null

            val canonicalRaw = document.selectFirst("link[rel=canonical]")?.absUrl("href").orEmpty().ifBlank { finalUrl }
            val canonical = normalizeSitemapArticleUrl(canonicalRaw).ifBlank { articleUrl }
            val publishedText = document.selectFirst("meta[property=article:published_time]")?.attr("content").orEmpty()
            val publishedAtFromPage = CentralNewsCollector.parseFlexibleDate(publishedText)
            val publishedAt = if (publishedAtFromPage > 0L) publishedAtFromPage else CentralNewsCollector.parseDateFromLink(canonical)
            val hasPublishedTime = publishedAtFromPage > 0L && Regex("\\d{1,2}:\\d{2}").containsMatchIn(publishedText)

            val description = document.selectFirst("meta[property=og:description]")?.attr("content").orEmpty()
                .ifBlank { document.selectFirst("meta[name=description]")?.attr("content").orEmpty() }
                .replace(Regex("\\s+"), " ").trim().take(700)

            return CentralNewsItem(title, canonical, description, publishedAt, hasPublishedTime)
        } catch (_: Exception) {
            return null
        } finally {
            connection.disconnect()
        }
    }
}
