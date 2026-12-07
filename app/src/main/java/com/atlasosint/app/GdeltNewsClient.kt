package com.atlasosint.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class GdeltArticle(
    val title: String,
    val url: String,
    val publishedAt: String?,
    val collectedAt: String,
    val excerpt: String,
    val contentHash: String
)

data class GdeltHttpResponse(
    val statusCode: Int,
    val contentType: String?,
    val body: String,
    val retryAfter: String? = null
)

fun interface GdeltHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): GdeltHttpResponse
}

class UrlConnectionGdeltTransport : GdeltHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): GdeltHttpResponse {
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported GDELT connection")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (public-source research)")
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
                    if (total > MAX_RESPONSE_BYTES) throw IOException("GDELT response is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return GdeltHttpResponse(status, connection.contentType, body, connection.getHeaderField("Retry-After"))
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

class GdeltNewsClient(
    private val transport: GdeltHttpTransport = UrlConnectionGdeltTransport(),
    private val waitForRateLimit: () -> Unit = { GdeltRateLimiter.await() },
    private val sleepBeforeRetry: (Long) -> Unit = { Thread.sleep(it) }
) {
    suspend fun search(query: String, timespan: String = "1d", maxRecords: Int = 25): List<GdeltArticle> {
        val normalizedQuery = query.trim()
        require(normalizedQuery.length in 2..200) { "关键词需为 2–200 个字符" }
        require(timespan in ALLOWED_TIMESPANS) { "时间范围不受支持" }
        require(maxRecords in 1..50) { "单次最多检索 50 条新闻" }

        return withContext(Dispatchers.IO) {
            val encodedQuery = URLEncoder.encode(normalizedQuery, StandardCharsets.UTF_8.name())
            val requestUrl = URL(
                "$ENDPOINT?query=$encodedQuery&mode=ArtList&format=json&maxrecords=$maxRecords&timespan=$timespan&sort=DateDesc"
            )
            var lastError: Exception? = null
            repeat(MAX_ATTEMPTS) { attempt ->
                waitForRateLimit()
                val response = try {
                    transport.get(requestUrl, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
                } catch (error: IOException) {
                    lastError = error
                    if (attempt + 1 < MAX_ATTEMPTS) {
                        sleepBeforeRetry(RETRY_DELAY_MILLIS)
                        return@repeat
                    }
                    throw GdeltSearchException("新闻源连接超时或网络不可用，请稍后重试。")
                }

                if (response.statusCode == 429 || response.statusCode in 500..599) {
                    if (attempt + 1 < MAX_ATTEMPTS) {
                        val retryDelay = if (response.statusCode == 429) {
                            retryAfterMillis(response.retryAfter)
                        } else {
                            RETRY_DELAY_MILLIS
                        }
                        sleepBeforeRetry(retryDelay)
                        return@repeat
                    }
                    val message = if (response.statusCode == 429) {
                        "GDELT 新闻源触发访问限流（HTTP 429），请等待一段时间后再试。"
                    } else {
                        "GDELT 新闻服务暂时故障（HTTP ${response.statusCode}），请稍后重试。"
                    }
                    throw GdeltSearchException(message)
                }
                if (response.statusCode !in 200..299) {
                    throw GdeltSearchException("GDELT 返回 HTTP ${response.statusCode}。")
                }
                if (response.contentType?.contains("json", ignoreCase = true) != true) {
                    throw GdeltSearchException("GDELT 返回了非 JSON 响应。")
                }
                return@withContext parseArticles(response.body)
            }
            throw GdeltSearchException(
                if (lastError != null) "新闻源暂时不可用，请稍后重试。" else "新闻源请求失败，请稍后重试。"
            )
        }
    }

    private fun retryAfterMillis(value: String?): Long {
        val seconds = value?.trim()?.toLongOrNull()
        return if (seconds != null) {
            seconds.coerceIn(5L, MAX_RETRY_AFTER_SECONDS) * 1_000L
        } else {
            RATE_LIMIT_RETRY_DELAY_MILLIS
        }
    }

    internal fun parseArticles(body: String): List<GdeltArticle> {
        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw GdeltSearchException("GDELT 返回的数据格式无效。")
        }
        val articles = root.optJSONArray("articles") ?: return emptyList()
        val collectedAt = Instant.now().toString()
        val results = mutableListOf<GdeltArticle>()
        for (index in 0 until articles.length()) {
            val item = articles.optJSONObject(index) ?: continue
            val title = item.optString("title").trim()
            val url = item.optString("url").trim()
            if (title.isBlank() || title.length > 500 || !isSafeHttpUrl(url)) continue
            val seenDate = item.optString("seendate").takeIf { it.isNotBlank() }
            val publishedAt = seenDate?.let(::parseGdeltDate)
            val domain = item.optString("domain").take(255)
            val language = item.optString("language").take(32)
            val country = item.optString("sourcecountry").take(64)
            val provenance = listOf(
                "provider=GDELT Project",
                domain.takeIf { it.isNotBlank() }?.let { "domain=$it" },
                language.takeIf { it.isNotBlank() }?.let { "language=$it" },
                country.takeIf { it.isNotBlank() }?.let { "source_country=$it" }
            ).filterNotNull().joinToString(" | ")
            val fingerprint = sha256(listOf(title, url, seenDate.orEmpty(), domain, language, country).joinToString("|"))
            results += GdeltArticle(
                title = title,
                url = url,
                publishedAt = publishedAt,
                collectedAt = collectedAt,
                excerpt = provenance.take(10_000),
                contentHash = fingerprint
            )
        }
        return results
    }

    private fun isSafeHttpUrl(value: String): Boolean = runCatching {
        val uri = java.net.URI(value)
        uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null && value.length <= 2048 && !value.any(Char::isWhitespace)
    }.getOrDefault(false)

    private fun parseGdeltDate(value: String): String? = runCatching {
        LocalDateTime.parse(value, GDELT_DATE_FORMAT).toInstant(ZoneOffset.UTC).toString()
    }.getOrNull()

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val ENDPOINT = "https://api.gdeltproject.org/api/v2/doc/doc"
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 15_000
        private const val MAX_ATTEMPTS = 2
        private const val RETRY_DELAY_MILLIS = 5_000L
        private const val RATE_LIMIT_RETRY_DELAY_MILLIS = 15_000L
        private const val MAX_RETRY_AFTER_SECONDS = 30L
        private val ALLOWED_TIMESPANS = setOf("15min", "1h", "6h", "12h", "1d", "3d", "7d", "30d", "3m")
        private val GDELT_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    }
}

class GdeltSearchException(message: String) : IOException(message)

private object GdeltRateLimiter {
    private const val MIN_INTERVAL_NANOS = 5_000_000_000L
    private var lastRequestAtNanos = 0L

    @Synchronized
    fun await() {
        val elapsed = System.nanoTime() - lastRequestAtNanos
        val remaining = MIN_INTERVAL_NANOS - elapsed
        if (remaining > 0) Thread.sleep(remaining / 1_000_000L)
        lastRequestAtNanos = System.nanoTime()
    }
}
