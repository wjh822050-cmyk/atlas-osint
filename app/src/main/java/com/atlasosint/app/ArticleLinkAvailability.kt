package com.atlasosint.app

import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks the actual article URL, not just the RSS endpoint.
 * Requests run on a background executor; short timeouts prevent dead feeds
 * from holding up refresh for long periods.
 */
internal object ArticleLinkAvailability {
    fun isReachable(link: String): Boolean {
        val url = try { URL(link) } catch (_: Exception) { return false }
        if (url.protocol != "https" || url.host.isBlank()) return false

        val connection = try { url.openConnection() as HttpURLConnection } catch (_: Exception) {
            return false
        }
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            )
            connection.setRequestProperty("Range", "bytes=0-0")
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            val code = connection.responseCode
            code in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }

    internal fun isSupportedArticleUrl(link: String): Boolean {
        val url = try { URL(link) } catch (_: Exception) { return false }
        return url.protocol == "https" && url.host.isNotBlank()
    }

    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 4_000
}
