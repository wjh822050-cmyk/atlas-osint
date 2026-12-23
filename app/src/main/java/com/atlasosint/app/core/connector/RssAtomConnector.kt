package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.SourceCandidate
import com.atlasosint.app.core.model.SourceDescriptor
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** First network adapter for public RSS 2.0 and Atom feeds. Invoke from a worker thread. */
class RssAtomConnector(
    private val parser: RssAtomParser = RssAtomParser()
) : PublicSourceConnector {
    override val id: String = "rss-atom-v1"

    override fun discover(seed: DiscoverySeed): List<SourceCandidate> =
        seed.startingUrls.distinct().map { url ->
            SourceCandidate(url, Instant.now(), "user_supplied_feed_url",
                rationale = "Explicit URL supplied for public RSS/Atom collection")
        }

    override fun collect(source: SourceDescriptor, request: CollectionRequest): CollectionBatch {
        require(AccessMethod.RSS_ATOM in source.accessMethods) {
            "Source is not registered for RSS/Atom access"
        }
        PublicNetworkAddress.requirePublicHttpUrl(source.canonicalUrl)
        val feedUrl = URL(source.canonicalUrl)
        val connection = (feedUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/atom+xml, application/rss+xml, application/xml, text/xml;q=0.9")
        }
        try {
            val code = connection.responseCode
            if (code in 300..399) throw IllegalStateException("Feed redirected; register its final public feed URL")
            if (code !in 200..299) throw IllegalStateException("Feed request failed with HTTP $code")
            if (connection.getHeaderFieldLong("Content-Length", -1L) > MAX_FEED_BYTES) {
                throw IllegalStateException("Feed exceeds the 4 MiB safety limit")
            }
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_FEED_BYTES) throw IllegalStateException("Feed exceeds the 4 MiB safety limit")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return CollectionBatch(parser.parse(bytes, source, request), completedAt = Instant.now())
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_FEED_BYTES = 4 * 1024 * 1024
        private const val USER_AGENT = "ATLAS-OSINT/0.21 (+public-feed-collector)"
    }
}
