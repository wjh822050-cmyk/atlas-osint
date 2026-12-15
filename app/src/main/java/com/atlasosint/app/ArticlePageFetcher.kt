package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Best-effort extraction from a registered original article URL.
 * Every redirect is validated before a request is made to its destination.
 */
internal class ArticlePageFetcher(
    private val openConnection: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    }
) {
    fun fetch(link: String): String? {
        var current = try { URL(link) } catch (_: Exception) { return null }
        if (!isAllowedArticleUrl(current.toString())) return null

        for (redirectCount in 0..MAX_REDIRECTS) {
            if (current.protocol != "https") return null
            val connection = try { openConnection(current) } catch (_: Exception) { return null }
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")

                val status = connection.responseCode
                if (status in REDIRECT_CODES) {
                    if (redirectCount == MAX_REDIRECTS) return null
                    val location = connection.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isBlank()) return null
                    val next = try { URL(current, location) } catch (_: Exception) { return null }
                    if (!isAllowedArticleUrl(next.toString())) return null
                    current = next
                    continue
                }
                if (status != HttpURLConnection.HTTP_OK) return null

                val contentType = connection.contentType.orEmpty().lowercase()
                if (!contentType.startsWith("text/html") &&
                    !contentType.startsWith("application/xhtml+xml")
                ) return null

                val declaredLength = connection.contentLengthLong
                if (declaredLength > MAX_RESPONSE_BYTES) return null
                val bytes = connection.inputStream.use { readBounded(it) } ?: return null
                return extractArticleText(bytes, current.toString())
            } catch (_: Exception) {
                return null
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    private fun readBounded(input: java.io.InputStream): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RESPONSE_BYTES) return null
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun extractArticleText(bytes: ByteArray, baseUri: String): String? =
        ByteArrayInputStream(bytes).use { input ->
            extractArticleText(Jsoup.parse(input, null, baseUri))
        }

    internal fun extractArticleText(html: String, baseUri: String): String? =
        extractArticleText(Jsoup.parse(html, baseUri))

    private fun extractArticleText(document: Document): String? {
        document.select(
            "script,style,noscript,nav,footer,header,aside,form,button," +
                ".advertisement,.advert,.related,.recommend,.share,.social"
        ).remove()

        val candidates = document.select(
            "[itemprop=articleBody],article,main,.article-body,.story-body," +
                ".article-content,.article__body,.content-body"
        )
        val extracted = candidates
            .map { it.text().trim() }
            .filter { it.length >= MIN_BODY_CHARACTERS }
            .maxByOrNull { it.length }
            ?: document.body()?.text()?.trim().orEmpty()

        val normalized = extracted
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_BODY_CHARACTERS)
        if (normalized.length < MIN_BODY_CHARACTERS) return null
        if (normalized.count { it in "。.!！？?" } < 2) return null
        return normalized
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val READ_TIMEOUT_MS = 6_000
        private const val MAX_REDIRECTS = 2
        private const val MAX_RESPONSE_BYTES = 1 * 1024 * 1024
        private const val MIN_BODY_CHARACTERS = 180
        private const val MAX_BODY_CHARACTERS = 100_000
        private const val USER_AGENT = "ATLAS-OSINT-Android/0.19.1"
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        internal fun isAllowedArticleUrl(link: String): Boolean {
            val uri = try { URI(link) } catch (_: Exception) { return false }
            if (!uri.scheme.equals("https", ignoreCase = true) ||
                uri.host.isNullOrBlank() ||
                uri.path.isNullOrBlank() ||
                uri.path == "/" ||
                uri.userInfo != null ||
                (uri.port != -1 && uri.port != 443)
            ) return false

            return NewsRssFeeds.all.any { it.acceptsArticleLink(link) } ||
                ChosunChineseSectionFeeds.isOriginalArticleUrl(link) ||
                GeneratedNewsSite.values().any { GeneratedNewsSectionFeeds.isOriginalArticleUrl(link, it) }
        }
    }
}
