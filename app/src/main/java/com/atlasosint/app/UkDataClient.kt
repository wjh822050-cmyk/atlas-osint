package com.atlasosint.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant

data class UkDataHttpResponse(val statusCode: Int, val body: String)

fun interface UkDataHttpTransport {
    fun post(url: URL, body: String, connectTimeoutMillis: Int, readTimeoutMillis: Int): UkDataHttpResponse
}

class UrlConnectionUkDataTransport : UkDataHttpTransport {
    override fun post(url: URL, body: String, connectTimeoutMillis: Int, readTimeoutMillis: Int): UkDataHttpResponse {
        require(url.protocol == "https" && url.host == ALLOWED_HOST) {
            "UK data host is not allowlisted"
        }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported UK data connection")
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (personal public-data research)")
            connection.outputStream.use { output ->
                output.write(body.toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) throw IOException("UK catalogue response is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return UkDataHttpResponse(status, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val ALLOWED_HOST = "ckan.publishing.service.gov.uk"
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

/** Searches UK Data.gov.uk CKAN catalogue metadata only; dataset files are not downloaded. */
class UkDataClient(
    private val transport: UkDataHttpTransport = UrlConnectionUkDataTransport()
) {
    suspend fun search(query: String, limit: Int = 10): List<GovernmentDataset> {
        val normalized = query.trim()
        require(normalized.length in 2..160) { "关键词需为 2–160 个字符" }
        require(limit in 1..20) { "单次最多检索 20 条英国政府数据目录记录" }
        val requestBody = JSONObject()
            .put("q", normalized)
            .put("rows", limit)
            .toString()
        return withContext(Dispatchers.IO) {
            val response = transport.post(URL(API_URL), requestBody, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
            if (response.statusCode !in 200..299) {
                throw IOException("英国 data.gov.uk 返回 HTTP " + response.statusCode)
            }
            parseResponse(response.body).take(limit)
        }
    }

    internal fun parseResponse(body: String): List<GovernmentDataset> {
        if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw IOException("英国政府数据目录响应超过大小限制")
        }
        try {
            val root = JSONObject(body)
            if (!root.optBoolean("success", false)) throw IOException("英国数据目录搜索未成功")
            val result = root.optJSONObject("result")
                ?: throw IOException("英国数据目录返回了无效结果")
            val records = result.optJSONArray("results")
                ?: throw IOException("英国数据目录返回了无效数据集列表")
            val collectedAt = Instant.now().toString()
            val items = mutableListOf<GovernmentDataset>()
            for (index in 0 until minOf(records.length(), MAX_RESULTS)) {
                val item = records.optJSONObject(index) ?: continue
                val slug = item.optString("name").trim()
                val title = item.optString("title").trim()
                if (!slug.matches(Regex("[A-Za-z0-9_-]{1,200}")) || title.isBlank()) continue
                val organization = item.optJSONObject("organization")
                val publisher = organization?.optString("title")
                    ?.takeIf { !it.isNullOrBlank() && it != "null" }
                val modifiedAt = item.optString("metadata_modified")
                    .takeIf { it.isNotBlank() && it != "null" }
                val excerpt = item.optString("notes")
                    .takeIf { it.isNotBlank() && it != "null" }
                val datasetUrl = "https://www.data.gov.uk/dataset/" + slug
                val hashInput = listOf(title, datasetUrl, modifiedAt.orEmpty(), excerpt.orEmpty()).joinToString("|")
                val hash = MessageDigest.getInstance("SHA-256")
                    .digest(hashInput.toByteArray(StandardCharsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                items += GovernmentDataset(
                    title = title.take(500),
                    url = datasetUrl,
                    publisher = publisher?.take(200),
                    modifiedAt = modifiedAt?.take(80),
                    excerpt = excerpt?.take(1000),
                    collectedAt = collectedAt,
                    contentHash = hash,
                    sourceName = "data.gov.uk"
                )
            }
            return items.distinctBy { it.url }
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            throw IOException("英国政府数据目录数据格式无效")
        }
    }

    companion object {
        private const val API_URL = "https://ckan.publishing.service.gov.uk/api/3/action/package_search"
        private const val CONNECT_TIMEOUT_MILLIS = 8_000
        private const val READ_TIMEOUT_MILLIS = 8_000
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_RESULTS = 20
    }
}
