package com.atlasosint.app

import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RssNewsProvider(val displayName: String, internal val feedUrls: List<String>) {
    ALL("全部来源", listOf(
        "https://feeds.bbci.co.uk/news/world/rss.xml",
        "https://feeds.bbci.co.uk/news/business/rss.xml",
        "https://feeds.bbci.co.uk/news/technology/rss.xml",
        "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
        "https://feeds.bbci.co.uk/news/health/rss.xml",
        "https://rss.dw.com/rdf/rss-en-all",
        "https://www.aljazeera.com/xml/rss/all.xml"
    )),
    BBC("BBC", listOf(
        "https://feeds.bbci.co.uk/news/world/rss.xml",
        "https://feeds.bbci.co.uk/news/business/rss.xml",
        "https://feeds.bbci.co.uk/news/technology/rss.xml",
        "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
        "https://feeds.bbci.co.uk/news/health/rss.xml"
    )),
    DEUTSCHE_WELLE("Deutsche Welle", listOf("https://rss.dw.com/rdf/rss-en-all")),
    AL_JAZEERA("Al Jazeera", listOf("https://www.aljazeera.com/xml/rss/all.xml"))
}

data class RssNewsArticle(
    val title: String,
    val url: String,
    val publishedAt: String?,
    val collectedAt: String,
    val excerpt: String,
    val contentHash: String
)

data class RssHttpResponse(
    val statusCode: Int,
    val contentType: String?,
    val body: String
)

fun interface RssHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): RssHttpResponse
}

internal object RssFeedHosts {
    val allowed = setOf("feeds.bbci.co.uk", "rss.dw.com", "www.aljazeera.com")
}

class UrlConnectionRssTransport : RssHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): RssHttpResponse {
        require(url.protocol == "https" && url.host in RssFeedHosts.allowed) {
            "RSS feed host is not allowlisted"
        }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported RSS connection")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (personal public-source reader)")
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) throw IOException("RSS response is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return RssHttpResponse(status, connection.contentType, body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
    }
}

class RssNewsClient(
    private val transport: RssHttpTransport = UrlConnectionRssTransport()
) {
    suspend fun search(query: String, provider: RssNewsProvider = RssNewsProvider.ALL, maxRecords: Int = 30): List<RssNewsArticle> {
        val normalizedQuery = query.trim()
        require(normalizedQuery.length in 2..200) { "关键词需为 2–200 个字符" }
        require(maxRecords in 1..50) { "单次最多检索 50 条新闻" }

        return withContext(Dispatchers.IO) {
            val matchingTerms = normalizeForSearch(normalizedQuery)
                .split(Regex("\\s+"))
                .filter(String::isNotBlank)
                .distinct()
            require(matchingTerms.isNotEmpty()) { "请输入有效关键词" }

            val collected = mutableListOf<RssNewsArticle>()
            var successfulFeeds = 0
            var lastError: IOException? = null
            provider.feedUrls.forEach { feedUrl ->
                try {
                    val response = transport.get(URL(feedUrl), CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
                    if (response.statusCode !in 200..299) {
                        lastError = RssSearchException("新闻 RSS 来源返回 HTTP ${response.statusCode}。")
                    } else if (response.contentType?.let { type ->
                            type.contains("xml", true) || type.contains("rss", true) || type.contains("text/plain", true)
                        } != true
                    ) {
                        lastError = RssSearchException("新闻 RSS 来源返回了非 XML 响应。")
                    } else {
                        successfulFeeds++
                        collected += parseFeed(response.body)
                    }
                } catch (error: IOException) {
                    lastError = error
                }
            }
            if (successfulFeeds == 0) {
                throw RssSearchException(
                    lastError?.message ?: "新闻 RSS 来源均连接失败或超时，请检查网络后重试。"
                )
            }

            collected.distinctBy { it.url }
                .filter { article ->
                    val searchableText = normalizeForSearch("${article.title} ${article.excerpt}")
                    matchingTerms.all { term ->
                        searchableText.split(Regex("\\s+")).any { word ->
                            word == term || word.contains(term)
                        }
                    }
                }
                .take(maxRecords)
        }
    }

    internal fun parseFeed(xml: String): List<RssNewsArticle> {
        if (xml.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw RssSearchException("RSS 数据超过大小限制。")
        }
        val parser = Xml.newPullParser()
        val results = mutableListOf<RssNewsArticle>()
        try {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            var inItem = false
            var currentTag = ""
            var title = ""
            var link = ""
            var description = ""
            var pubDate = ""
            while (event != XmlPullParser.END_DOCUMENT && results.size < MAX_FEED_ITEMS) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase(Locale.ROOT)
                        if (tag == "item") {
                            inItem = true
                            title = ""
                            link = ""
                            description = ""
                            pubDate = ""
                        } else if (inItem) {
                            currentTag = tag
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                        when (currentTag) {
                            "title" -> title += parser.text
                            "link" -> link += parser.text
                            "description" -> description += parser.text
                            "pubdate" -> pubDate += parser.text
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.lowercase(Locale.ROOT)
                        if (tag == "item" && inItem) {
                            val normalizedTitle = title.trim().take(500)
                            val normalizedUrl = link.trim()
                            if (normalizedTitle.isNotBlank() && isSafeHttpUrl(normalizedUrl)) {
                                val excerpt = Html.fromHtml(description, Html.FROM_HTML_MODE_COMPACT)
                                    .toString().trim().take(10_000)
                                val publishedAt = parseDate(pubDate.trim())
                                val fingerprint = sha256(
                                    listOf(normalizedTitle, normalizedUrl, publishedAt.orEmpty(), excerpt)
                                        .joinToString("|")
                                )
                                results += RssNewsArticle(
                                    normalizedTitle,
                                    normalizedUrl,
                                    publishedAt,
                                    Instant.now().toString(),
                                    excerpt,
                                    fingerprint
                                )
                            }
                            inItem = false
                            currentTag = ""
                        } else if (inItem && tag == currentTag) {
                            currentTag = ""
                        }
                    }
                }
                event = parser.nextToken()
            }
        } catch (error: RssSearchException) {
            throw error
        } catch (_: Exception) {
            throw RssSearchException("新闻 RSS 数据格式无效。")
        }
        return results.distinctBy { it.url }
    }

    private fun normalizeForSearch(value: String): String =
        java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    private fun isSafeHttpUrl(value: String): Boolean = runCatching {
        val uri = java.net.URI(value)
        uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") &&
            !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            value.length <= 2048 && !value.any(Char::isWhitespace)
    }.getOrDefault(false)

    private fun parseDate(value: String): String? = runCatching {
        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toString()
    }.recoverCatching {
        Instant.parse(value).toString()
    }.getOrNull()

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 15_000
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_FEED_ITEMS = 100
    }
}

class RssSearchException(message: String) : IOException(message)
