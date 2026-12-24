package com.atlasosint.app

import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class CentralNewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val hasPublishedTime: Boolean = true
)

internal object CentralNewsCollector {
    // All 11 categories published on CNA's official RSS service, including entertainment.
    // Use only RSS-provided title, lead, publication time and original URL; retain CNA attribution.
    val sources = listOf(
        "中央通訊社·政治" to "https://feeds.feedburner.com/rsscna/politics",
        "中央通訊社·國際" to "https://feeds.feedburner.com/rsscna/intworld",
        "中央通訊社·兩岸" to "https://feeds.feedburner.com/rsscna/mainland",
        "中央通訊社·產經證券" to "https://feeds.feedburner.com/rsscna/finance",
        "中央通訊社·科技" to "https://feeds.feedburner.com/rsscna/technology",
        "中央通訊社·生活" to "https://feeds.feedburner.com/rsscna/lifehealth",
        "中央通訊社·社會" to "https://feeds.feedburner.com/rsscna/social",
        "中央通訊社·地方" to "https://feeds.feedburner.com/rsscna/local",
        "中央通訊社·文化" to "https://feeds.feedburner.com/rsscna/culture",
        "中央通訊社·運動" to "https://feeds.feedburner.com/rsscna/sport",
        "中央通訊社·娛樂" to "https://feeds.feedburner.com/rsscna/stars"
    )

    const val atomFeed = "https://www.cna.com.tw/atomfeed_cfp.xml"

    // Public CNA video listing pages. Only card title/date/link metadata is read; media is not downloaded.
    val videoIndexPages = listOf(
        "中央通訊社·影音·首頁" to "https://www.cna.com.tw/video",
        "中央通訊社·影音·最新影片" to "https://www.cna.com.tw/video/latest",
        "中央通訊社·影音·海外特派" to "https://www.cna.com.tw/video/foreign",
        "中央通訊社·影音·文化+" to "https://www.cna.com.tw/video/culture",
        "中央通訊社·影音·新聞節目" to "https://www.cna.com.tw/video/globalview",
        "中央通訊社·影音·專題" to "https://www.cna.com.tw/video/project",
        "中央通訊社·影音·午晚間新聞" to "https://www.cna.com.tw/video/project/243",
        "中央通訊社·影音·直播" to "https://www.cna.com.tw/video/project/238"
    )

    val videoIndexUrls = videoIndexPages.map { it.second }
    val allSources = sources +
        listOf("中央通訊社·全站即時" to atomFeed) +
        videoIndexPages

    fun fetchVideoIndex(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val document = Jsoup.connect(sourceUrl)
            .userAgent("ATLAS-OSINT/0.31 Android")
            .header("Accept", "text/html,application/xhtml+xml")
            .timeout(18000)
            .followRedirects(true)
            .get()

        val results = LinkedHashMap<String, CentralNewsItem>()
        for (anchor in document.select("a[href]")) {
            val link = normalizeVideoUrl(anchor.absUrl("href"))
            if (link.isBlank()) continue

            val title = anchor.selectFirst(".itemTitle, .swiperTitle, h2")
                ?.text()?.replace(Regex("\\s+"), " ")?.trim()
                .orEmpty()
                .ifBlank { anchor.attr("title").trim() }
            if (title.isBlank()) continue

            val dateText = anchor.selectFirst(".time")?.text()?.trim().orEmpty()
            val publishedAt = parseVideoDate(dateText)
            val hasTime = Regex("\\d{1,2}:\\d{2}").containsMatchIn(dateText)

            val item = CentralNewsItem(
                title = title,
                link = link,
                summary = "",
                publishedAt = publishedAt,
                hasPublishedTime = hasTime && publishedAt > 0L
            )
            val existing = results[link]
            if (existing == null || (existing.publishedAt <= 0L && item.publishedAt > 0L)) {
                results[link] = item
            }
        }
        return results.values.toList()
    }

    private fun normalizeVideoUrl(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (host != "www.cna.com.tw" && host != "cna.com.tw") return ""
        if (uri.scheme !in setOf("http", "https")) return ""
        val path = uri.path.orEmpty()
        if (!Regex("^/video/[^/]+/\\d+/?$").matches(path)) return ""
        if (path.startsWith("/video/project/")) return ""
        return "https://www.cna.com.tw" + path.removeSuffix("/")
    }

    private fun parseVideoDate(value: String): Long {
        if (value.isBlank()) return 0L
        val normalized = value
            .replace("上午", "AM")
            .replace("下午", "PM")
            .replace(Regex("\\s+"), " ")
            .trim()
        val patterns = listOf(
            "yyyy/MM/dd a hh:mm:ss",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd"
        )
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Taipei")
            }
            val parsed = format.parse(normalized, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }

    fun fetchAtom(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.31 Android")
        connection.setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml, */*")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException("$sourceName HTTP $responseCode")
            connection.inputStream.use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)

                val results = LinkedHashMap<String, CentralNewsItem>()
                var current: MutableMap<String, String>? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "entry") {
                                current = mutableMapOf()
                            } else if (current != null) {
                                when (tag) {
                                    "title", "summary", "published", "updated" -> {
                                        current[tag] = parser.nextText().trim()
                                    }
                                    "link" -> {
                                        val rel = parser.getAttributeValue(null, "rel")
                                        val href = parser.getAttributeValue(null, "href").orEmpty().trim()
                                        if (href.isNotBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                            current["link"] = href
                                        }
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.substringAfter(':').equals("entry", ignoreCase = true)) {
                                current?.let { fields ->
                                    val title = fields["title"].orEmpty().trim()
                                    val link = normalizeCnaUrl(fields["link"].orEmpty())
                                    val date = fields["published"].orEmpty().ifBlank { fields["updated"].orEmpty() }
                                    val publishedAt = parseAtomDate(date)
                                    if (title.isNotBlank() && link.isNotBlank()) {
                                        results[link] = CentralNewsItem(
                                            title = title,
                                            link = link,
                                            summary = fields["summary"].orEmpty().take(700),
                                            publishedAt = publishedAt
                                        )
                                    }
                                }
                                current = null
                            }
                        }
                    }
                    event = parser.next()
                }
                return results.values.toList()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeCnaUrl(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        if (uri.scheme !in setOf("http", "https")) return ""
        if (host != "cna.com.tw" && host != "www.cna.com.tw" && !host.endsWith(".cna.com.tw")) return ""
        return uri.toASCIIString().let { link ->
            if (link.startsWith("http://", ignoreCase = true)) "https://" + link.substringAfter("://") else link
        }
    }

    private fun parseAtomDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssZ"
        )
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = format.parse(value, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
