package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Collects the publicly visible Liveuamap event listings.
 *
 * The public home page is used to discover region/topic pages dynamically.
 * Only visible event-card metadata and Liveuamap story URLs are retained.
 * Third-party images and social-network text/media are not copied.
 */
internal object LiveuamapCollector {
    const val SOURCE_NAME = "Liveuamap·全球地区与主题公开事件"
    const val HOME_URL = "https://liveuamap.com/"
    val source = SOURCE_NAME to HOME_URL

    private val eventPath = Regex("/(?:[a-z]{2}/)?\\d{4}/\\d{1,2}-[a-z]+-\\d{1,2}-", RegexOption.IGNORE_CASE)
    private val excludedHosts = setOf("www.liveuamap.com", "me.liveuamap.com", "cdn.liveuamap.com")

    fun fetchAll(): List<UNPublicItem> {
        val home = load(HOME_URL)
        val pages = linkedMapOf<String, String>()
        pages[HOME_URL] = "Liveuamap·全球"
        for (anchor in home.select("a[href]")) {
            val uri = safeUri(anchor.absUrl("href")) ?: continue
            val host = uri.host.lowercase(Locale.ROOT)
            if (!host.endsWith(".liveuamap.com") || host in excludedHosts) continue
            if (uri.path.orEmpty().isNotBlank() && uri.path != "/") continue
            val label = anchor.text().replace(Regex("\\s+"), " ").trim()
                .ifBlank { anchor.attr("title").trim() }
            if (label.isBlank()) continue
            pages.putIfAbsent("https://$host/", "Liveuamap·$label")
        }

        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures = pages.map { (url, name) ->
                pool.submit(Callable { collectPage(name, url) })
            }
            val combined = mutableListOf<UNPublicItem>()
            futures.forEach { future ->
                try {
                    combined.addAll(future.get())
                } catch (_: Exception) {
                    // A region may be temporarily unavailable; keep results from healthy regions.
                }
            }
            return combined.distinctBy { it.link }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun collectPage(sourceName: String, pageUrl: String): List<UNPublicItem> {
        val document = load(pageUrl)
        val output = linkedMapOf<String, UNPublicItem>()
        for (anchor in document.select("a[href]")) {
            val link = safeUri(anchor.absUrl("href"))?.toASCIIString() ?: continue
            val uri = URI(link)
            if (!uri.host.lowercase(Locale.ROOT).endsWith(".liveuamap.com") &&
                uri.host.lowercase(Locale.ROOT) != "liveuamap.com") continue
            if (!eventPath.containsMatchIn(uri.path.orEmpty())) continue

            val card = generateSequence(anchor as Element?) { it.parent() }
                .take(6)
                .firstOrNull { node ->
                    val text = node.text().replace(Regex("\\s+"), " ").trim()
                    text.length in 25..1200 && node.select("a[href]").size <= 8
                }
            val cardText = card?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val location = anchor.text().replace(Regex("\\s+"), " ").trim()
            val imageTitle = anchor.selectFirst("img[alt]")?.attr("alt").orEmpty().trim()
            val explicitTitle = anchor.attr("title").trim()
            val title = when {
                explicitTitle.length >= 12 -> explicitTitle
                imageTitle.length >= 12 -> imageTitle
                cardText.length >= 18 -> cardText
                location.length >= 12 -> location
                else -> ""
            }.take(420)
            if (title.isBlank()) continue

            val publishedAt = parseEventDate(uri.path.orEmpty())
            val summary = if (cardText.isNotBlank() && cardText != title) cardText.take(650) else ""
            output[link] = UNPublicItem(
                title = title,
                link = link,
                summary = summary,
                publishedAt = publishedAt,
                hasPublishedTime = publishedAt > 0L
            )
        }
        return output.values.toList()
    }

    private fun load(url: String) = Jsoup.connect(url)
        .userAgent("ATLAS-OSINT/0.37 Android (public-page collector; attribution: liveuamap.com)")
        .header("Accept", "text/html,application/xhtml+xml")
        .timeout(20000)
        .maxBodySize(3 * 1024 * 1024)
        .followRedirects(true)
        .get()

    private fun safeUri(value: String): URI? {
        return try {
            val uri = URI(value)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.scheme !in setOf("http", "https")) return null
            if (host != "liveuamap.com" && !host.endsWith(".liveuamap.com")) return null
            URI("https", null, host, -1, uri.path, uri.query, null)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseEventDate(path: String): Long {
        val match = Regex("/(\\d{4})/(\\d{1,2})-([a-z]+)-(\\d{1,2})-", RegexOption.IGNORE_CASE)
            .find(path) ?: return 0L
        return try {
            val value = "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}-${match.groupValues[4]}"
            SimpleDateFormat("yyyy-d-MMMM-HH", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
