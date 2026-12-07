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

data class EuDataHttpResponse(val statusCode: Int, val body: String)

fun interface EuDataHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): EuDataHttpResponse
}

class UrlConnectionEuDataTransport : EuDataHttpTransport {
    override fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): EuDataHttpResponse {
        require(url.protocol == "https" && url.host == ALLOWED_HOST) {
            "EU data host is not allowlisted"
        }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported EU data connection")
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
                    if (total > MAX_RESPONSE_BYTES) throw IOException("EU catalogue response is too large")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return EuDataHttpResponse(status, body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val ALLOWED_HOST = "data.europa.eu"
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

/** Searches EU public catalogue metadata through its documented read-only CKAN API. */
class EuDataClient(
    private val transport: EuDataHttpTransport = UrlConnectionEuDataTransport()
) {
    suspend fun search(query: String, limit: Int = 10): List<GovernmentDataset> {
        val normalized = query.trim()
        require(normalized.length in 2..160) { "关键词需为 2–160 个字符" }
        require(limit in 1..40) { "单次最多检索 40 条欧盟政府数据目录记录" }
        val encoded = URLEncoder.encode(normalized, StandardCharsets.UTF_8.name())
        return withContext(Dispatchers.IO) {
            val collected = mutableListOf<GovernmentDataset>()
            var offset = 0
            while (offset < limit) {
                val pageSize = minOf(PAGE_SIZE, limit - offset)
                val endpoint = URL(API_URL + "?q=" + encoded + "&rows=" + pageSize + "&start=" + offset)
                val response = transport.get(endpoint, CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS)
                if (response.statusCode !in 200..299) {
                    throw IOException("欧盟 data.europa.eu 返回 HTTP " + response.statusCode)
                }
                val page = parseResponse(response.body)
                collected += page
                if (page.size < pageSize) break
                offset += pageSize
            }
            collected.distinctBy { it.url }.take(limit)
        }
    }

    internal fun parseResponse(body: String): List<GovernmentDataset> {
        if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw IOException("欧盟政府数据目录响应超过大小限制")
        }
        try {
            val root = JSONObject(body)
            if (!root.optBoolean("success", false)) throw IOException("欧盟数据目录搜索未成功")
            val result = root.optJSONObject("result")
                ?: throw IOException("欧盟数据目录返回了无效结果")
            val records = result.optJSONArray("results")
                ?: throw IOException("欧盟数据目录返回了无效数据集列表")
            val collectedAt = Instant.now().toString()
            val items = mutableListOf<GovernmentDataset>()
            for (index in 0 until minOf(records.length(), MAX_RESULTS)) {
                val item = records.optJSONObject(index) ?: continue
                val slug = item.optString("name").trim().ifBlank { item.optString("id").trim() }
                val title = item.optString("title").trim()
                if (!slug.matches(Regex("[A-Za-z0-9._-]{1,200}")) || title.isBlank()) continue
                val organization = item.optJSONObject("organization")
                val publisher = organization?.optString("title")
                    ?.takeIf { !it.isNullOrBlank() && it != "null" }
                val modifiedAt = item.optString("metadata_modified")
                    .takeIf { it.isNotBlank() && it != "null" }
                val excerpt = item.optString("notes")
                    .takeIf { it.isNotBlank() && it != "null" }
                val datasetUrl = "https://data.europa.eu/data/datasets/" + slug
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
                    sourceName = "data.europa.eu"
                )
            }
            return items.distinctBy { it.url }
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            throw IOException("欧盟政府数据目录数据格式无效")
        }
    }

    companion object {
        private const val API_URL = "https://data.europa.eu/api/hub/search/ckan/package_search"
        private const val CONNECT_TIMEOUT_MILLIS = 8_000
        private const val READ_TIMEOUT_MILLIS = 8_000
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_RESULTS = 20
        private const val PAGE_SIZE = 20
    }
}
