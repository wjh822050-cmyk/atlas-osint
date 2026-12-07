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

data class GovernmentDataset(
    val title: String,
    val url: String,
    val publisher: String?,
    val modifiedAt: String?,
    val excerpt: String?,
    val collectedAt: String,
    val contentHash: String,
    val sourceName: String = "Data.gov"
)

data class DataGovHttpResponse(val statusCode: Int, val body: String)

fun interface DataGovHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): DataGovHttpResponse
}

class UrlConnectionDataGovTransport : DataGovHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): DataGovHttpResponse {
        require(url.protocol == "https" && url.host == ALLOWED_HOST) {
            "Government data host is not allowlisted"
        }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported government data connection")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (personal public-data research)")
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
                    if (total > MAX_RESPONSE_BYTES) throw IOException("Government catalogue response is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return DataGovHttpResponse(status, body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val ALLOWED_HOST = "catalog.data.gov"
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

/** Searches the current public Data.gov catalogue API; dataset files are never downloaded. */
class DataGovClient(
    private val transport: DataGovHttpTransport = UrlConnectionDataGovTransport()
) {
    suspend fun search(query: String, limit: Int = 10): List<GovernmentDataset> {
        val normalized = query.trim()
        require(normalized.length in 2..160) { "关键词需为 2–160 个字符" }
        require(limit in 1..20) { "单次最多检索 20 条政府数据目录记录" }
        val encoded = URLEncoder.encode(normalized, StandardCharsets.UTF_8.name())
        val endpoint = URL(API_URL + "?q=" + encoded + "&rows=" + limit)
        return withContext(Dispatchers.IO) {
            val response = transport.get(endpoint, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
            if (response.statusCode !in 200..299) {
                throw IOException("Data.gov 返回 HTTP " + response.statusCode)
            }
            parseResponse(response.body).take(limit)
        }
    }

    internal fun parseResponse(body: String): List<GovernmentDataset> {
        if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw IOException("政府数据目录响应超过大小限制")
        }
        try {
            val root = JSONObject(body)
            val result = root.optJSONObject("result")
                ?: throw IOException("Data.gov 返回了无效结果")
            val results = result.optJSONArray("results")
                ?: throw IOException("Data.gov 返回了无效数据集列表")
            val collectedAt = Instant.now().toString()
            val items = mutableListOf<GovernmentDataset>()
            for (index in 0 until minOf(results.length(), MAX_RESULTS)) {
                val item = results.optJSONObject(index) ?: continue
                val slug = item.optString("name").trim().ifBlank { item.optString("slug").trim() }
                val title = item.optString("title").trim()
                if (!slug.matches(Regex("[A-Za-z0-9._-]{1,200}")) || title.isBlank()) continue
                val organization = item.optJSONObject("organization")
                val publisher = organization?.optString("title")
                    ?.takeIf { !it.isNullOrBlank() && it != "null" }
                    ?: item.optString("publisher").takeIf { it.isNotBlank() && it != "null" }
                val modifiedAt = item.optString("metadata_modified")
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: item.optString("modified").takeIf { it.isNotBlank() && it != "null" }
                val excerpt = item.optString("notes")
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: item.optString("description").takeIf { it.isNotBlank() && it != "null" }
                val datasetUrl = "https://catalog.data.gov/dataset/" + slug
                val hashInput = listOf(title, datasetUrl, modifiedAt.orEmpty(), excerpt.orEmpty()).joinToString("|")
                val hash = MessageDigest.getInstance("SHA-256")
                    .digest(hashInput.toByteArray(StandardCharsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                items += GovernmentDataset(
                    title.take(500),
                    datasetUrl,
                    publisher?.trim()?.takeIf { it.isNotBlank() && it != "null" }?.take(200),
                    modifiedAt?.take(80),
                    excerpt?.take(1000),
                    collectedAt,
                    hash
                )
            }
            return items.distinctBy { it.url }
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            throw IOException("政府数据目录数据格式无效")
        }
    }

    companion object {
        private const val API_URL = "https://catalog.data.gov/api/3/action/package_search"
        private const val CONNECT_TIMEOUT_MILLIS = 8_000
        private const val READ_TIMEOUT_MILLIS = 8_000
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_RESULTS = 20
    }
}
