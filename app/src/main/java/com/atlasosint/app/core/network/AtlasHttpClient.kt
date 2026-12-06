package com.atlasosint.app.core.network

import com.atlasosint.app.core.config.AtlasConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class AtlasHttpResponse(val statusCode: Int, val body: String)

fun interface AtlasHttpTransport {
    fun get(url: URL, connectTimeoutMillis: Int, readTimeoutMillis: Int): AtlasHttpResponse
}

/** Uses the platform TLS stack and never follows redirects to a different endpoint. */
class UrlConnectionTransport : AtlasHttpTransport {
    override fun get(
        url: URL,
        connectTimeoutMillis: Int,
        readTimeoutMillis: Int
    ): AtlasHttpResponse {
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Unsupported HTTP connection")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { readBounded(it) }.orEmpty()
            return AtlasHttpResponse(statusCode, body)
        } finally {
            connection.disconnect()
        }
    }

    private fun readBounded(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RESPONSE_BYTES) {
                throw IOException("HTTP response exceeds the supported size")
            }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
    }
}

class AtlasHttpStatusException(val statusCode: Int) :
    Exception("Backend returned HTTP $statusCode")

/**
 * Small GET client for the personal backend. Transient transport failures are retried with
 * bounded backoff; HTTP error responses and TLS failures are not blindly retried.
 */
class AtlasHttpClient(
    private val configStore: AtlasConfigStore,
    private val transport: AtlasHttpTransport = UrlConnectionTransport(),
    private val retryPolicyFactory: (Int) -> RetryPolicy = { retries ->
        RetryPolicy(maxRetries = retries)
    }
) {
    suspend fun get(path: String): AtlasHttpResponse {
        val config = configStore.load()
        val baseUrl = config.apiBaseUrl
            ?: throw IllegalStateException("API base URL has not been configured")
        val normalizedPath = validateRelativePath(path)
        val endpoint = URI(baseUrl.trimEnd('/') + normalizedPath).toURL()

        return withContext(Dispatchers.IO) {
            retryPolicyFactory(config.maxNetworkRetries).execute {
                val response = transport.get(
                    endpoint,
                    config.connectTimeoutMillis,
                    config.readTimeoutMillis
                )
                if (response.statusCode !in 200..299) {
                    throw AtlasHttpStatusException(response.statusCode)
                }
                response
            }
        }
    }

    private fun validateRelativePath(path: String): String {
        require(path.isNotBlank() && path.length <= MAX_PATH_LENGTH && !path.any(Char::isWhitespace)) {
            "API path is invalid"
        }
        val uri = runCatching { URI(path) }
            .getOrElse { throw IllegalArgumentException("API path is invalid") }
        require(
            path.startsWith("/") &&
                !path.startsWith("//") &&
                uri.scheme == null &&
                uri.rawAuthority == null &&
                uri.fragment == null
        ) { "API path must be relative to the configured backend" }
        return path
    }

    companion object {
        private const val MAX_PATH_LENGTH = 2048
    }
}
