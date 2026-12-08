package com.atlasosint.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale

enum class GovernmentDataProvider(val sourceName: String, val region: String) {
    US("美国政府开放数据", "美国"),
    EU("欧盟政府开放数据", "欧盟"),
    UK("英国政府开放数据", "英国")
}

data class GovernmentDataHttpResponse(val statusCode: Int, val body: String)

fun interface GovernmentDataHttpTransport {
    fun request(
        url: URL,
        method: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMillis: Int,
        readTimeoutMillis: Int
    ): GovernmentDataHttpResponse
}

class UrlConnectionGovernmentDataTransport : GovernmentDataHttpTransport {
    override fun request(
        url: URL,
        method: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMillis: Int,
        readTimeoutMillis: Int
    ): GovernmentDataHttpResponse {
        require(url.protocol == "https" && url.host in ALLOWED_HOSTS) { "政府数据目录请求地址无效" }
        require(method == "GET" || method == "POST") { "政府数据目录请求方法无效" }
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported government catalog connection")
        try {
            connection.requestMethod = method
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0 (personal public-source reader)")
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (method == "POST") {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.orEmpty().toByteArray(StandardCharsets.UTF_8)) }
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
                    if (total > MAX_RESPONSE_BYTES) throw IOException("政府数据目录响应超过大小限制")
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }.orEmpty()
            return GovernmentDataHttpResponse(status, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private val ALLOWED_HOSTS = setOf("api.gsa.gov", "data.europa.eu", "www.data.gov.uk")
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

internal data class GovernmentSearchRequest(
    val url: URL,
    val method: String,
    val body: String?,
    val headers: Map<String, String>
)

class GovernmentDataSearchClient(
    private val transport: GovernmentDataHttpTransport = UrlConnectionGovernmentDataTransport()
) {
    suspend fun search(query: String, provider: GovernmentDataProvider, maxRecords: Int = 30): List<UnifiedSearchResult> {
        val normalized = query.trim()
        require(normalized.length in 2..160) { "关键词需为 2–160 个字符" }
        require(maxRecords in 1..50) { "单次最多检索 50 条政府数据集" }
        val request = buildSearchRequest(provider, normalized, maxRecords)
        return withContext(Dispatchers.IO) {
            val response = transport.request(
                request.url, request.method, request.body, request.headers,
                CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT_MILLIS
            )
            if (response.statusCode !in 200..299) {
                throw IOException(provider.sourceName + "返回 HTTP " + response.statusCode)
            }
            parseResponse(provider, response.body, normalized).take(maxRecords)
        }
    }

    internal fun buildSearchRequest(provider: GovernmentDataProvider, query: String, maxRecords: Int): GovernmentSearchRequest {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return when (provider) {
            GovernmentDataProvider.US -> GovernmentSearchRequest(
                URL("https://api.gsa.gov/technology/datagov/v4/search?q=" + encoded + "&per_page=" + maxRecords),
                "GET", null, mapOf("X-Api-Key" to "DEMO_KEY")
            )
            GovernmentDataProvider.EU -> GovernmentSearchRequest(
                URL("https://data.europa.eu/api/hub/search/search"),
                "POST",
                JSONObject().put("q", query).put("filters", JSONArray().put("dataset"))
                    .put("page", 0).put("limit", maxRecords).toString(),
                emptyMap()
            )
            GovernmentDataProvider.UK -> GovernmentSearchRequest(
                URL("https://www.data.gov.uk/api/action/package_search"),
                "POST",
                JSONObject().put("q", query).put("rows", maxRecords).toString(),
                emptyMap()
            )
        }
    }

    internal fun parseResponse(provider: GovernmentDataProvider, body: String, query: String): List<UnifiedSearchResult> {
        if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
            throw IOException("政府数据目录响应超过大小限制")
        }
        val root = runCatching { JSONObject(body) }
            .getOrElse { throw IOException(provider.sourceName + "返回的数据格式无效") }
        if (provider == GovernmentDataProvider.UK && !root.optBoolean("success", false)) {
            throw IOException("英国政府数据目录报告检索失败")
        }
        val records = when (provider) {
            GovernmentDataProvider.US -> root.optJSONArray("results")
            GovernmentDataProvider.EU -> root.optJSONArray("results")
                ?: root.optJSONObject("result")?.optJSONArray("results")
                ?: root.optJSONArray("items")
            GovernmentDataProvider.UK -> root.optJSONObject("result")?.optJSONArray("results")
        } ?: throw IOException(provider.sourceName + "响应缺少数据集列表")

        val ranked = mutableListOf<Pair<UnifiedSearchResult, Int>>()
        val collectedAt = Instant.now().toString()
        for (index in 0 until minOf(records.length(), MAX_RECORDS)) {
            val record = records.optJSONObject(index) ?: continue
            val title = readText(record, "title").trim().take(500)
            if (title.isBlank()) continue
            val identifier = firstNonBlank(
                readText(record, "identifier"), readText(record, "id"), readText(record, "name"),
                readText(record, "slug"), readText(record, "uri")
            )
            if (identifier.isBlank()) continue

            val dcat = record.optJSONObject("dcat")
            val accessLevel = firstNonBlank(
                readText(record, "accessLevel"),
                readText(record, "access_rights"),
                readText(record, "accessRights"),
                dcat?.let { readText(it, "accessLevel") }.orEmpty()
            )
            if (isRestrictedAccess(accessLevel)) continue
            val description = firstNonBlank(
                readText(record, "description"), readText(record, "notes"),
                readText(record, "abstract"), dcat?.let { readText(it, "description") }.orEmpty()
            ).take(5000)
            val keywords = readArray(record, "keyword", "keywords", "tags")
            val excerpt = listOf(description, keywords).filter(String::isNotBlank)
                .joinToString(" · ").take(6000).takeIf { it.isNotBlank() }
            val score = searchRelevanceScore(query, title, excerpt) ?: continue
            val publisher = readPublisher(record).take(300).takeIf { it.isNotBlank() }
            val updatedAt = firstNonBlank(
                readText(record, "modified"), readText(record, "metadata_modified"),
                readText(record, "last_harvested_date"), readText(record, "updated"),
                dcat?.let { readText(it, "modified") }.orEmpty()
            ).takeIf { it.isNotBlank() }
            val publishedAt = firstNonBlank(
                readText(record, "issued"), readText(record, "metadata_created"),
                readText(record, "created"), dcat?.let { readText(it, "issued") }.orEmpty()
            ).takeIf { it.isNotBlank() }
            val url = resolveDatasetUrl(provider, record, identifier) ?: continue
            val contentHash = sha256(listOf(provider.name, identifier, title, url, excerpt.orEmpty()).joinToString("|"))
            val result = UnifiedSearchResult(
                id = "government:" + provider.name.lowercase(Locale.ROOT) + ":" + contentHash,
                title = title,
                url = url,
                sourceName = provider.sourceName,
                sourceType = UnifiedSearchSourceType.GOVERNMENT_DATA,
                region = provider.region,
                publishedAt = publishedAt,
                sourceUpdatedAt = updatedAt,
                collectedAt = collectedAt,
                excerpt = excerpt,
                contentHash = contentHash,
                publisher = publisher
            )
            if (isValidUnifiedSearchResult(result)) ranked += result to score
        }
        return ranked.sortedWith(
            compareByDescending<Pair<UnifiedSearchResult, Int>> { it.second }
                .thenByDescending { it.first.sourceUpdatedAt ?: it.first.publishedAt ?: "" }
        ).map { it.first }.distinctBy { it.url }
    }

    private fun resolveDatasetUrl(provider: GovernmentDataProvider, record: JSONObject, identifier: String): String? {
        val dcat = record.optJSONObject("dcat")
        val explicit = firstNonBlank(
            readText(record, "landingPage"), readText(record, "landing_page"), readText(record, "url"),
            readText(record, "uri"), dcat?.let { readText(it, "landingPage") }.orEmpty()
        )
        if (isOfficialDatasetUrl(provider, explicit)) return explicit
        val segmentValue = when (provider) {
            GovernmentDataProvider.US -> firstNonBlank(readText(record, "slug"), readText(record, "name"), identifier)
            GovernmentDataProvider.EU -> firstNonBlank(readText(record, "id"), identifier)
            GovernmentDataProvider.UK -> firstNonBlank(readText(record, "name"), readText(record, "slug"), identifier)
        }
        val segment = URLEncoder.encode(segmentValue, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return when (provider) {
            GovernmentDataProvider.US -> "https://catalog.data.gov/dataset/" + segment
            GovernmentDataProvider.EU -> {
                if (segmentValue.startsWith("http://") || segmentValue.startsWith("https://")) {
                    segmentValue.takeIf { isOfficialDatasetUrl(provider, it) }
                } else "https://data.europa.eu/data/datasets/" + segment
            }
            GovernmentDataProvider.UK -> "https://www.data.gov.uk/dataset/" + segment
        }
    }

    private fun isOfficialDatasetUrl(provider: GovernmentDataProvider, value: String): Boolean = runCatching {
        val uri = java.net.URI(value)
        val expectedHost = when (provider) {
            GovernmentDataProvider.US -> "catalog.data.gov"
            GovernmentDataProvider.EU -> "data.europa.eu"
            GovernmentDataProvider.UK -> "data.gov.uk"
        }
        uri.scheme?.lowercase(Locale.ROOT) == "https" && uri.host?.lowercase(Locale.ROOT) in setOf(expectedHost, "www.$expectedHost") &&
            uri.rawUserInfo == null && value.length <= 2048 && !value.any(Char::isWhitespace)
    }.getOrDefault(false)

    private fun isRestrictedAccess(value: String): Boolean {
        val normalized = value.lowercase(Locale.ROOT).replace('_', '-').replace(' ', '-')
        return normalized.contains("restricted") ||
            normalized.contains("non-public") ||
            normalized.contains("nonpublic") ||
            normalized.contains("confidential") ||
            normalized == "closed"
    }

    private fun readPublisher(record: JSONObject): String {
        val direct = readText(record, "publisher")
        if (direct.isNotBlank()) return direct
        val dcatPublisher = record.optJSONObject("dcat")?.optJSONObject("publisher")
        val nestedPublisher = dcatPublisher?.let { firstNonBlank(readText(it, "name"), readText(it, "title")) }.orEmpty()
        if (nestedPublisher.isNotBlank()) return nestedPublisher
        val organization = record.optJSONObject("organization")
        val organizationName = organization?.let { firstNonBlank(readText(it, "name"), readText(it, "title")) }.orEmpty()
        if (organizationName.isNotBlank()) return organizationName
        val catalog = record.optJSONObject("catalog")
        return catalog?.let { firstNonBlank(readText(it, "title"), readText(it, "name")) }.orEmpty()
    }

    private fun readText(record: JSONObject, key: String): String {
        val value = record.opt(key) ?: return ""
        return when (value) {
            is String -> value.trim()
            is JSONObject -> firstNonBlank(
                value.optString("name"), value.optString("title"),
                value.optString("en"), value.optString("@value"), value.optString("label")
            )
            is JSONArray -> (0 until value.length()).mapNotNull { index ->
                when (val item = value.opt(index)) {
                    is String -> item.takeIf(String::isNotBlank)
                    is JSONObject -> firstNonBlank(item.optString("name"), item.optString("title"), item.optString("en"))
                        .takeIf(String::isNotBlank)
                    else -> null
                }
            }.joinToString(" ")
            else -> ""
        }
    }

    private fun readArray(record: JSONObject, vararg keys: String): String =
        keys.asSequence().map { readText(record, it) }.firstOrNull(String::isNotBlank).orEmpty()

    private fun firstNonBlank(vararg values: String): String = values.firstOrNull(String::isNotBlank).orEmpty()

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 15_000
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_RECORDS = 50
    }
}
