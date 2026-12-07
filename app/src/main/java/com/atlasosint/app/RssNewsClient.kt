package com.atlasosint.app

import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    BBC("BBC", listOf(
        "https://feeds.bbci.co.uk/news/world/rss.xml",
        "https://feeds.bbci.co.uk/news/business/rss.xml",
        "https://feeds.bbci.co.uk/news/technology/rss.xml",
        "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
        "https://feeds.bbci.co.uk/news/health/rss.xml",
        "https://feeds.bbci.co.uk/news/uk/rss.xml",
        "https://feeds.bbci.co.uk/news/politics/rss.xml",
        "https://feeds.bbci.co.uk/news/education/rss.xml",
        "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml",
        "https://feeds.bbci.co.uk/news/world/africa/rss.xml",
        "https://feeds.bbci.co.uk/news/world/asia/rss.xml"
    )),
    DEUTSCHE_WELLE("Deutsche Welle", listOf(
        "https://rss.dw.com/rdf/rss-en-all",
        "https://rss.dw.com/rdf/rss-en-top",
        "https://rss.dw.com/rdf/rss-en-world",
        "https://rss.dw.com/rdf/rss-en-ger",
        "https://rss.dw.com/rdf/rss-en-eu",
        "https://rss.dw.com/rdf/rss-en-asia",
        "https://rss.dw.com/rdf/rss-en-bus"
    )),
    AL_JAZEERA("Al Jazeera", listOf("https://www.aljazeera.com/xml/rss/all.xml")),
    EURONEWS("Euronews", listOf(
        "https://www.euronews.com/rss",
        "https://www.euronews.com/rss?format=mrss&level=theme&name=european-union",
        "https://www.euronews.com/rss?format=mrss&level=vertical&name=my-europe",
        "https://www.euronews.com/rss?format=mrss&level=theme&name=news",
        "https://www.euronews.com/rss?format=mrss&level=vertical&name=business",
        "https://www.euronews.com/rss?format=mrss&level=vertical&name=earth",
        "https://www.euronews.com/rss?format=mrss&level=vertical&name=health"
    ))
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
    val allowed = setOf("feeds.bbci.co.uk", "rss.dw.com", "www.aljazeera.com", "www.euronews.com")
}

class UrlConnectionRssTransport : RssHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): RssHttpResponse {
        var currentUrl = url
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            require(currentUrl.protocol == "https" && currentUrl.host in RssFeedHosts.allowed) {
                "RSS redirect target is not an allowlisted HTTPS host"
            }
            val connection = currentUrl.openConnection() as? HttpURLConnection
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
                if (status in REDIRECT_CODES) {
                    if (redirectCount == MAX_REDIRECTS) throw IOException("RSS redirect limit exceeded")
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("RSS redirect has no Location header")
                    currentUrl = URL(currentUrl, location)
                    return@repeat
                }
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
        throw IOException("RSS redirect could not be resolved")
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_REDIRECTS = 3
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

class RssNewsClient(
    private val transport: RssHttpTransport = UrlConnectionRssTransport()
) {
    suspend fun search(query: String, provider: RssNewsProvider = RssNewsProvider.BBC, maxRecords: Int = 30): List<RssNewsArticle> {
        val normalizedQuery = query.trim()
        require(normalizedQuery.length in 2..200) { "关键词需为 2–200 个字符" }
        require(maxRecords in 1..50) { "单次最多检索 50 条新闻" }

        return withContext(Dispatchers.IO) {
            val matchingTerms = normalizeForSearch(normalizedQuery)
                .split(Regex("\\s+"))
                .filter(String::isNotBlank)
                .distinct()
            require(matchingTerms.isNotEmpty()) { "请输入有效关键词" }

            val feedResults = coroutineScope {
                provider.feedUrls.map { feedUrl ->
                    async(Dispatchers.IO) {
                        try {
                            val response = transport.get(URL(feedUrl), CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
                            when {
                                response.statusCode !in 200..299 -> Triple(false, emptyList<RssNewsArticle>(), RssSearchException("新闻 RSS 来源返回 HTTP ${response.statusCode}。"))
                                response.contentType?.let { type -> type.contains("xml", true) || type.contains("rss", true) || type.contains("text/plain", true) } != true -> Triple(false, emptyList<RssNewsArticle>(), RssSearchException("新闻 RSS 来源返回了非 XML 响应。"))
                                else -> Triple(true, parseFeed(response.body), null)
                            }
                        } catch (error: IOException) {
                            Triple(false, emptyList<RssNewsArticle>(), error)
                        }
                    }
                }.awaitAll()
            }
            val successfulFeeds = feedResults.count { it.first }
            val collected = feedResults.flatMap { it.second }
            val lastError = feedResults.mapNotNull { it.third }.lastOrNull()
            if (successfulFeeds == 0) {
                throw RssSearchException(
                    lastError?.message ?: "新闻 RSS 来源均连接失败或超时，请检查网络后重试。"
                )
            }

            collected.distinctBy { it.url }
                .filter { article ->
                    val searchableText = normalizeForSearch("${article.title} ${article.excerpt}")
                    // RSS feeds are broad current-article feeds, not query endpoints.
                    // OR matching avoids dropping an otherwise relevant article just because
                    // the publisher omitted one of several words from its short summary.
                    matchingTerms.any { term -> searchableText.contains(term) }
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
