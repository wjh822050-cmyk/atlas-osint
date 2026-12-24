package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class LowyPublicItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val hasPublishedTime: Boolean
)

internal object LowyCollector {
    private const val BASE = "https://www.lowyinstitute.org"

    // Official public discovery pages and the Institute's public interactive research products.
    val sources = listOf(
        "Lowy Institute·研究总览" to "$BASE/research",
        "Lowy Institute·全部出版物" to "$BASE/publications",
        "Lowy Institute·主题目录" to "$BASE/topics",
        "Lowy Institute·The Interpreter评论" to "$BASE/the-interpreter",
        "Lowy Institute·The Interpreter历史档案" to "$BASE/the-interpreter/archive",
        "Lowy Institute·活动与会议" to "$BASE/events",
        "Lowy Institute·公开视频" to "$BASE/videos",
        "Lowy Institute·播客" to "$BASE/podcasts",
        "Lowy Institute·演讲" to "$BASE/speeches",
        "Lowy Institute·外部发表作品" to "$BASE/external-publications",
        "Lowy Institute·研究项目" to "$BASE/research/programs-projects",
        "Lowy Institute·专家与人员" to "$BASE/people",
        "Lowy Institute·亚洲实力指数" to "$BASE/asia-power-index",
        "Lowy Institute·民意调查" to "$BASE/lowy-institute-poll",
        "Lowy Institute·太平洋援助地图" to "$BASE/pacific-aid-map",
        "Lowy Institute·东南亚援助地图" to "$BASE/southeast-asia-aid-map",
        "Lowy Institute·全球外交指数" to "$BASE/global-diplomacy-index",
        "Lowy Institute·东南亚影响力指数" to "$BASE/southeast-asia-influence-index",
        "Lowy Institute·亚洲实力指数数据平台" to "https://power.lowyinstitute.org/"
    )

    private val landingResources = setOf(
        "/asia-power-index", "/lowy-institute-poll", "/pacific-aid-map",
        "/southeast-asia-aid-map", "/global-diplomacy-index",
        "/southeast-asia-influence-index"
    )

    private val allowedHosts = setOf(
        "lowyinstitute.org", "www.lowyinstitute.org", "power.lowyinstitute.org",
        "youtube.com", "www.youtube.com", "youtu.be",
        "open.spotify.com", "podcasts.apple.com", "soundcloud.com"
    )

    fun fetch(sourceName: String, sourceUrl: String): List<LowyPublicItem> {
        val results = linkedMapOf<String, LowyPublicItem>()
        var pageUrl = sourceUrl
        var pageCount = 0

        while (pageUrl.isNotBlank() && pageCount < 4) {
            pageCount++
            val document = Jsoup.connect(pageUrl)
                .userAgent("ATLAS-OSINT/0.37 Android")
                .header("Accept", "text/html,application/xhtml+xml")
                .timeout(18000)
                .followRedirects(true)
                .get()

            val sourceUri = URI(pageUrl)
            val sourcePath = sourceUri.path.orEmpty().trimEnd('/').ifBlank { "/" }
            if (pageCount == 1 && sourceUri.host == "power.lowyinstitute.org") {
                val title = document.selectFirst("h1")?.text()?.trim().orEmpty().ifBlank { "Asia Power Index data platform" }
                val summary = document.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty()
                results[sourceUrl] = LowyPublicItem(title, sourceUrl, summary.take(700), 0L, false)
            } else if (pageCount == 1 && sourcePath in landingResources) {
                val title = document.selectFirst("h1")?.text()?.trim().orEmpty()
                val summary = document.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty()
                if (title.isNotBlank()) {
                    results[sourceUrl] = LowyPublicItem(title, sourceUrl, summary.take(700), 0L, false)
                }
            }

            val anchors = document.select("main a[href], article a[href], [role=main] a[href]")
                .ifEmpty { document.select("a[href]") }
            for (anchor in anchors) {
                val link = normalizeLink(anchor.absUrl("href")) ?: continue
                if (link == normalizeLink(sourceUrl)) continue
                val title = anchor.text().replace(Regex("\\s+"), " ").trim()
                    .ifBlank { anchor.attr("aria-label").trim() }
                    .ifBlank { anchor.attr("title").trim() }
                    .ifBlank { anchor.selectFirst("img[alt]")?.attr("alt")?.trim().orEmpty() }
                if (title.length < 12 || isNavigationOrTaxonomy(link)) continue

                val card = anchor.parents().firstOrNull {
                    it.tagName() in setOf("article", "li") ||
                        it.classNames().any { name -> name.contains("card") || name.contains("teaser") || name.contains("result") || name.contains("publication") }
                } ?: anchor.parent()
                val cardText = card?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                val dateText = findDateText(cardText)
                val publishedAt = parseDate(dateText)
                val summary = cardText
                    .replace(title, "")
                    .replace(dateText, "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(700)

                val item = LowyPublicItem(title.take(400), link, summary, publishedAt, false)
                val old = results[link]
                if (old == null || (old.publishedAt == 0L && item.publishedAt > 0L) ||
                    (old.summary.isBlank() && item.summary.isNotBlank())) {
                    results[link] = item
                }
            }

            // Follow only an explicit public pagination link, with a strict per-source bound.
            val next = document.selectFirst("a[rel=next], a[aria-label*=Next], a[aria-label*=next]")
                ?.absUrl("href")
                ?.let { normalizeLink(it) }
                .orEmpty()
            pageUrl = if (next.isNotBlank() && next != normalizeLink(sourceUrl) && pageCount < 4) next else ""
        }
        return results.values.toList()
    }

    private fun normalizeLink(value: String): String? {
        if (value.isBlank()) return null
        val uri = try { URI(value) } catch (_: Exception) { return null }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (uri.scheme !in setOf("http", "https") || host !in allowedHosts) return null
        if (uri.path.orEmpty().endsWith(".pdf", ignoreCase = true)) {
            return uri.toASCIIString().let { if (it.startsWith("http://")) "https://" + it.substringAfter("://") else it }
        }
        if (uri.path.orEmpty().isBlank()) return uri.toASCIIString()
        val clean = URI(
            "https",
            null,
            host,
            -1,
            uri.path,
            uri.query,
            null
        ).toASCIIString()
        return clean
    }

    private fun isNavigationOrTaxonomy(link: String): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return true }
        val path = uri.path.orEmpty().trimEnd('/').ifBlank { "/" }
        if (path == "/" || path in landingResources) return true
        if (path in setOf(
                "/research", "/publications", "/topics", "/the-interpreter",
                "/the-interpreter/archive", "/events", "/videos", "/podcasts",
                "/speeches", "/external-publications", "/research/programs-projects",
                "/people", "/search", "/about", "/privacy", "/terms"
            )) return true
        if (path.startsWith("/topics/") || path.startsWith("/people/") ||
            path.startsWith("/tag/") || path.startsWith("/category/")) return true
        return false
    }

    private fun findDateText(value: String): String {
        val patterns = listOf(
            Regex("\\b\\d{1,2}\\s+[A-Za-z]{3,9}\\s+20\\d{2}\\b"),
            Regex("\\b[A-Za-z]{3,9}\\s+\\d{1,2},?\\s+20\\d{2}\\b"),
            Regex("\\b20\\d{2}-\\d{2}-\\d{2}\\b")
        )
        return patterns.firstNotNullOfOrNull { it.find(value)?.value }.orEmpty()
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf("d MMMM yyyy", "d MMM yyyy", "MMMM d, yyyy", "MMM d, yyyy", "yyyy-MM-dd")
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = format.parse(value, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
