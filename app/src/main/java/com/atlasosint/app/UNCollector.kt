package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class UNPublicItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val hasPublishedTime: Boolean
)

internal object UNCollector {
    // Official Chinese UN site discovery pages, including institutional and topic indexes.
    val sources = listOf(
        "联合国·中文·新闻" to "https://www.un.org/zh/news",
        "联合国·中文·新闻活动总览" to "https://www.un.org/zh/events-and-news/",
        "联合国·中文·全站网址索引" to "https://www.un.org/zh/site-index",
        "联合国·中文·文件与报告" to "https://www.un.org/zh/our-work/documents",
        "联合国·中文·大会" to "https://www.un.org/zh/ga",
        "联合国·中文·大会新闻与会议报道" to "https://www.un.org/zh/ga/news/",
        "联合国·中文·安全理事会" to "https://www.un.org/zh/sc",
        "联合国·中文·经社理事会" to "https://www.un.org/zh/ecosoc",
        "联合国·中文·图书馆与研究资源" to "https://www.un.org/zh/library",
        "联合国·中文·新闻和媒体" to "https://www.un.org/zh/node/138009",
        "联合国·中文·传播新闻" to "https://www.un.org/zh/department-global-communications/getting-news-out",
        "联合国·中文·媒体资源" to "https://www.un.org/zh/media/accreditation/resources.shtml",
        "联合国·中文·官方社交媒体目录" to "https://www.un.org/zh/get-involved/social-media",
        "联合国·中文·大会RSS目录" to "https://www.un.org/zh/ga/rss/index.shtml",
        "联合国数字图书馆·中文检索入口" to "https://digitallibrary.un.org/search?ln=zh",
        "联合国正式文件系统入口" to "https://documents.un.org/"
    )

    // UN News is an official UN-system news product; feeds are public RSS endpoints.
    val rssSources = listOf(
        "联合国新闻·中文" to "https://news.un.org/feed/subscribe/zh/news/all/rss.xml",
        "联合国新闻·英文" to "https://news.un.org/feed/subscribe/en/news/all/rss.xml",
        "联合国新闻·法文" to "https://news.un.org/feed/subscribe/fr/news/all/rss.xml",
        "联合国新闻·西班牙文" to "https://news.un.org/feed/subscribe/es/news/all/rss.xml",
        "联合国新闻·俄文" to "https://news.un.org/feed/subscribe/ru/news/all/rss.xml",
        "联合国新闻·阿拉伯文" to "https://news.un.org/feed/subscribe/ar/news/all/rss.xml",
        "联合国新闻·葡萄牙文" to "https://news.un.org/feed/subscribe/pt-br/news/all/rss.xml",
        "联合国新闻·斯瓦希里文" to "https://news.un.org/feed/subscribe/sw/news/all/rss.xml",
        "联合国新闻·印地文" to "https://news.un.org/feed/subscribe/hi/news/all/rss.xml"
    )

    private val allowedHosts = setOf(
        "un.org", "www.un.org", "news.un.org", "documents.un.org",
        "digitallibrary.un.org", "research.un.org", "treaties.un.org",
        "data.un.org", "ask.un.org", "media.un.org", "webtv.un.org",
        "press.un.org", "static.un.org", "gadebate.un.org", "journal.un.org"
    )

    fun fetch(sourceName: String, sourceUrl: String): List<UNPublicItem> {
        val document = Jsoup.connect(sourceUrl)
            .userAgent("ATLAS-OSINT/0.37 Android")
            .header("Accept", "text/html,application/xhtml+xml,application/xml")
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
            .timeout(22000)
            .maxBodySize(3 * 1024 * 1024)
            .followRedirects(true)
            .get()

        val results = linkedMapOf<String, UNPublicItem>()
        for (anchor in document.select("main a[href], article a[href], .view-content a[href], .field-content a[href], a[href]")) {
            val link = normalize(anchor.absUrl("href")) ?: continue
            if (link == normalize(sourceUrl)) continue
            val title = anchor.selectFirst("h1,h2,h3,h4,.title,.field-title")?.text()
                ?.replace(Regex("\\s+"), " ")?.trim()
                .orEmpty()
                .ifBlank { anchor.attr("title").trim() }
                .ifBlank { anchor.text().replace(Regex("\\s+"), " ").trim() }
            if (title.length !in 8..300) continue
            if (title.lowercase(Locale.ROOT) in setOf("read more", "more", "learn more", "阅读更多", "了解更多", "更多")) continue
            if (!isLikelyPublicRecord(link)) continue

            val container = generateSequence(anchor as Element?) { it.parent() }
                .take(5)
                .firstOrNull { it.selectFirst("time[datetime], time, .date, .field-date, .published") != null }
            val dateNode = container?.selectFirst("time[datetime], time, .date, .field-date, .published")
            val dateText = listOfNotNull(dateNode?.attr("datetime"), dateNode?.text()).joinToString(" ")
            val date = parseDate(dateText)
            val summary = container?.selectFirst("p, .summary, .description")?.text()?.trim().orEmpty().take(700)
            val item = UNPublicItem(
                title = title,
                link = link,
                summary = summary,
                publishedAt = date,
                hasPublishedTime = date > 0L && Regex("\\d{1,2}:\\d{2}").containsMatchIn(dateText)
            )
            val old = results[link]
            if (old == null || (old.publishedAt == 0L && item.publishedAt > 0L)) results[link] = item
        }
        return results.values.toList()
    }

    private fun normalize(value: String): String? {
        return try {
            val uri = URI(value)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.scheme !in setOf("http", "https") || host !in allowedHosts) return null
            if (uri.path.isNullOrBlank()) return null
            URI("https", null, host, -1, uri.path, uri.query, null).toASCIIString()
        } catch (_: Exception) {
            null
        }
    }

    private fun isLikelyPublicRecord(link: String): Boolean {
        val uri = URI(link)
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        if (path in setOf("/", "/zh", "/zh/", "/zh/news", "/zh/our-work/documents", "/zh/library")) return false
        if (path.matches(Regex(".*/(contact|about|privacy|accessibility|copyright|sitemap)(/.*)?"))) return false
        if (path.matches(Regex(".*/(search|login|user|account)(/.*)?"))) return false
        return path.length > 5
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val normalized = value.replace("年", "-").replace("月", "-").replace("日", " ")
            .replace(Regex("\\s+"), " ").trim()
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm", "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed: Date? = format.parse(normalized, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
