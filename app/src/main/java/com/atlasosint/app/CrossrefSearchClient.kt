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

data class CrossrefWork(
    val title: String,
    val url: String,
    val publishedAt: String?,
    val collectedAt: String,
    val excerpt: String?,
    val publisher: String?,
    val contentHash: String
)

data class CrossrefHttpResponse(val statusCode: Int, val body: String)

fun interface CrossrefHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): CrossrefHttpResponse
}

/** Bounded HTTPS-only Crossref REST client. One request is made per user search. */
class UrlConnectionCrossrefTransport : CrossrefHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): CrossrefHttpResponse {
        require(url.protocol == "https" && url.host == API_HOST) {
            "Crossref 请求地址无效"
        }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported Crossref connection")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
            connection.setRequestProperty("Pragma", "no-cache")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (personal public research)")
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
                    if (total > MAX_RESPONSE_BYTES) throw IOException("Crossref 响应超过大小限制")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return CrossrefHttpResponse(status, body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val API_HOST = "api.crossref.org"
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

class CrossrefSearchClient(
    private val transport: CrossrefHttpTransport = UrlConnectionCrossrefTransport()
) {
    suspend fun search(query: String, maxRecords: Int = 30): List<CrossrefWork> {
        val normalized = query.trim()
        require(normalized.length in 2..160) { "关键词需为 2–160 个字符" }
        require(maxRecords in 1..50) { "单次最多检索 50 条学术资料" }
        val encoded = URLEncoder.encode(normalized, StandardCharsets.UTF_8.name())
        val endpoint = URL(
            "https://api.crossref.org/works?query.bibliographic=$encoded&rows=$maxRecords" +
                "&select=DOI,title,author,published,created,URL,abstract,publisher"
        )
        return withContext(Dispatchers.IO) {
            val response = transport.get(endpoint, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
            if (response.statusCode !in 200..299) {
                throw IOException("Crossref 返回 HTTP ${response.statusCode}")
            }
            parse(response.body)
        }
    }

    internal fun parse(body: String): List<CrossrefWork> {
        if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw IOException("Crossref 响应超过大小限制")
        }
        val message = runCatching { JSONObject(body).getJSONObject("message") }
            .getOrElse { throw IOException("Crossref 返回的数据格式无效") }
        val items = message.optJSONArray("items") ?: return emptyList()
        val collectedAt = Instant.now().toString()
        val results = mutableListOf<CrossrefWork>()
        for (index in 0 until minOf(items.length(), MAX_RECORDS)) {
            val item = items.optJSONObject(index) ?: continue
            val title = item.optJSONArray("title")?.optString(0).orEmpty().trim().take(500)
            val doi = item.optString("DOI").trim()
            if (title.isBlank() || !isSafeDoi(doi)) continue
            val url = "https://doi.org/$doi"
            val publishedAt = readDate(item.optJSONObject("published"))
                ?: readDate(item.optJSONObject("created"))
            val abstract = item.optString("abstract").takeIf { it.isNotBlank() }
                ?.replace(Regex("<[^>]*>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()?.take(4000)
            val publisher = item.optString("publisher").takeIf { it.isNotBlank() }?.take(300)
            val hashInput = listOf(doi.lowercase(), title, publishedAt.orEmpty(), abstract.orEmpty())
                .joinToString("|")
            results += CrossrefWork(
                title = title,
                url = url,
                publishedAt = publishedAt,
                collectedAt = collectedAt,
                excerpt = abstract,
                publisher = publisher,
                contentHash = sha256(hashInput)
            )
        }
        return results.distinctBy { it.url }
    }

    private fun readDate(value: JSONObject?): String? {
        val parts = value?.optJSONArray("date-parts")?.optJSONArray(0) ?: return null
        if (parts.length() < 1) return null
        val year = parts.optInt(0, 0)
        if (year !in 1000..9999) return null
        val month = parts.optInt(1, 1).coerceIn(1, 12)
        val day = parts.optInt(2, 1).coerceIn(1, 31)
        return "%04d-%02d-%02dT00:00:00Z".format(year, month, day)
    }

    private fun isSafeDoi(value: String): Boolean =
        value.length in 5..300 &&
            value.startsWith("10.") &&
            value.none { it.isWhitespace() || it.isISOControl() || it == '<' || it == '>' }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 15_000
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_RECORDS = 50
    }
}

fun CrossrefWork.toUnifiedSearchResult(): UnifiedSearchResult =
    UnifiedSearchResult(
        id = "academic:$contentHash",
        title = title,
        url = url,
        sourceName = "Crossref",
        sourceType = UnifiedSearchSourceType.ACADEMIC,
        region = null,
        publishedAt = publishedAt,
        sourceUpdatedAt = null,
        collectedAt = collectedAt,
        excerpt = excerpt,
        contentHash = contentHash,
        publisher = publisher
    )
