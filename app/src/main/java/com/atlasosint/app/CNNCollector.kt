package com.atlasosint.app

import org.jsoup.Jsoup
import java.net.URI
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class CNNItem(
    val title: String,
    val link: String,
    val publishedAt: Long,
    val hasPublishedTime: Boolean
)

internal object CNNCollector {
    const val newsSitemap = "https://www.cnn.com/sitemap/news.xml"
    const val homepage = "https://edition.cnn.com/"
    val sources = listOf(
        "CNN·全站新闻报道（官方新闻Sitemap）" to newsSitemap,
        "CNN·首页最新报道" to homepage
    )

    fun fetch(sourceName: String, sourceUrl: String): List<CNNItem> {
        val document = Jsoup.connect(sourceUrl)
            .userAgent("ATLAS-OSINT/0.38 (Android; public-news-metadata)")
            .header("Accept", "application/xml,text/xml,text/html,application/xhtml+xml")
            .timeout(25000).followRedirects(true).get()
        val results = LinkedHashMap<String, CNNItem>()
        if (sourceUrl == newsSitemap) {
            for (node in document.select("url")) {
                val link = canonicalUrl(node.children().firstOrNull {
                    it.tagName().substringAfter(':').equals("loc", true)
                }?.text().orEmpty())
                if (link.isBlank()) continue
                val title = node.getAllElements().firstOrNull {
                    it.tagName().substringAfter(':').equals("title", true) &&
                        it.parents().any { p -> p.tagName().substringAfter(':').equals("news", true) }
                }?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                    .ifBlank { titleFromUrl(link) }
                if (title.length !in 5..300) continue
                val dateText = node.getAllElements().firstOrNull {
                    it.tagName().substringAfter(':').equals("publication_date", true)
                }?.text().orEmpty()
                val published = parseDate(dateText).takeIf { it > 0L } ?: parseDateFromUrl(link)
                results[link] = CNNItem(title, link, published, dateText.contains('T') && published > 0L)
            }
        } else {
            for (a in document.select("a[href]")) {
                val link = canonicalUrl(a.absUrl("href"))
                if (!isArticleUrl(link)) continue
                val title = a.selectFirst("h1,h2,h3,h4,[class*=headline],[class*=title]")
                    ?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                    .ifBlank { a.attr("aria-label").trim() }
                    .ifBlank { a.attr("title").trim() }
                    .ifBlank { a.text().replace(Regex("\\s+"), " ").trim() }
                if (title.length !in 5..300) continue
                val item = CNNItem(title, link, parseDateFromUrl(link), false)
                val old = results[link]
                if (old == null || (old.publishedAt <= 0L && item.publishedAt > 0L)) results[link] = item
            }
        }
        return results.values.toList()
    }

    private fun canonicalUrl(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { URI(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (uri.scheme !in setOf("http", "https") || (host != "cnn.com" && !host.endsWith(".cnn.com"))) return ""
        val path = uri.path.orEmpty()
        if (path.isBlank() || path.startsWith("/sitemap/") || path.startsWith("/newsletters/")) return ""
        return "https://www.cnn.com" + path
    }

    private fun isArticleUrl(value: String): Boolean {
        if (value.isBlank()) return false
        val path = try { URI(value).path.orEmpty() } catch (_: Exception) { return false }
        return Regex("^/(20\\d{2}/\\d{1,2}/\\d{1,2}/|world/|travel/|science/|us/|business/|sport/|health/|climate/|politics/|style/|entertainment/|tech/|opinions/|media/|investing/|weather/|middleeast/|africa/|americas/)[^?#]+$")
            .containsMatchIn(path) && !path.endsWith(".xml")
    }

    private fun titleFromUrl(value: String): String {
        val slug = try { URI(value).path.orEmpty().substringAfterLast('/') } catch (_: Exception) { "" }
        return slug.replace(Regex("-(intl|hnk|vis|vrtc|digvid|scli|spc|ftrs|wellness)(-[a-z]+)?$"), "")
            .replace('-', ' ').trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    private fun parseDateFromUrl(value: String): Long {
        val path = try { URI(value).path.orEmpty() } catch (_: Exception) { return 0L }
        val m = Regex("/(20\\d{2})/(\\d{1,2})/(\\d{1,2})/").find(path) ?: return 0L
        return parseDate(m.groupValues[1] + "-" + m.groupValues[2].padStart(2, '0') + "-" + m.groupValues[3].padStart(2, '0'))
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        for (pattern in listOf("yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd")) {
            val f = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = f.parse(value.trim(), ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
