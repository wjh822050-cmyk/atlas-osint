package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.LinkedHashMap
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
    // All 11 official CNA RSS categories, including entertainment.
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

    val atomFeeds = listOf(
        "中央通訊社·全站即時 Atom" to "https://www.cna.com.tw/atomfeed_cfp.xml",
        "中央社 Focus Taiwan·日本語 Atom" to "https://japan.focustaiwan.tw/atomfeed_JpnWeb.xml"
    )
    val atomFeedUrls = atomFeeds.map { it.second }

    const val podcastFeed = "https://feed.firstory.me/rss/user/ckr5rwe5o9zaj0812nm4bz3ak"
    val podcastSources = listOf("中央社好POD·全部節目" to podcastFeed)

    const val googleNewsSitemap = "https://www.cna.com.tw/GoogleNewsSitemap_fromRemote_cfp.xml"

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

    // Public, first-party index pages across CNA's four Focus Taiwan language editions and specialist services.
    // Only card title/date/original URL metadata is retained; no article body, photo or audio/video is copied.
    val publicIndexPages = listOf(
        "中央社 Focus Taiwan·英文·最新" to "https://focustaiwan.tw/news",
        "中央社 Focus Taiwan·英文·編輯選讀" to "https://focustaiwan.tw/editorspicks",
        "中央社 Focus Taiwan·英文·照片索引" to "https://focustaiwan.tw/photos",
        "中央社 Focus Taiwan·英文·影音索引" to "https://focustaiwan.tw/video",
        "中央社 Focus Taiwan·英文·政治" to "https://focustaiwan.tw/politics",
        "中央社 Focus Taiwan·英文·商業" to "https://focustaiwan.tw/business",
        "中央社 Focus Taiwan·英文·社會" to "https://focustaiwan.tw/society",
        "中央社 Focus Taiwan·英文·科技" to "https://focustaiwan.tw/sci-tech",
        "中央社 Focus Taiwan·英文·文化" to "https://focustaiwan.tw/culture",
        "中央社 Focus Taiwan·英文·運動" to "https://focustaiwan.tw/sports",

        "中央社 Focus Taiwan·日文·最新" to "https://japan.focustaiwan.tw/news",
        "中央社 Focus Taiwan·日文·政治" to "https://japan.focustaiwan.tw/politics",
        "中央社 Focus Taiwan·日文·兩岸" to "https://japan.focustaiwan.tw/cross-strait",
        "中央社 Focus Taiwan·日文·社會" to "https://japan.focustaiwan.tw/society",
        "中央社 Focus Taiwan·日文·經濟" to "https://japan.focustaiwan.tw/economy",
        "中央社 Focus Taiwan·日文·觀光" to "https://japan.focustaiwan.tw/travel",
        "中央社 Focus Taiwan·日文·文化" to "https://japan.focustaiwan.tw/culture",
        "中央社 Focus Taiwan·日文·藝能運動" to "https://japan.focustaiwan.tw/entertainment-sport",
        "中央社 Focus Taiwan·日文·推薦" to "https://japan.focustaiwan.tw/recommend",
        "中央社 Focus Taiwan·日文·專欄" to "https://japan.focustaiwan.tw/column",
        "中央社 Focus Taiwan·日文·旅行會話" to "https://japan.focustaiwan.tw/talk",
        "中央社 Focus Taiwan·日文·新聞稿" to "https://japan.focustaiwan.tw/ad",
        "中央社 Focus Taiwan·日文·照片索引" to "https://japan.focustaiwan.tw/photos",

        "中央社 Focus Taiwan·印尼文·最新" to "https://indonesia.focustaiwan.tw/news",
        "中央社 Focus Taiwan·印尼文·影音" to "https://indonesia.focustaiwan.tw/video",
        "中央社 Focus Taiwan·印尼文·政治" to "https://indonesia.focustaiwan.tw/politics",
        "中央社 Focus Taiwan·印尼文·台灣生活" to "https://indonesia.focustaiwan.tw/life",
        "中央社 Focus Taiwan·印尼文·社會" to "https://indonesia.focustaiwan.tw/society",
        "中央社 Focus Taiwan·印尼文·商業科技" to "https://indonesia.focustaiwan.tw/business",
        "中央社 Focus Taiwan·印尼文·文化運動" to "https://indonesia.focustaiwan.tw/culture",
        "中央社 Focus Taiwan·印尼文·新聞稿" to "https://indonesia.focustaiwan.tw/ad",

        "中央社 Focus Taiwan·西班牙文·最新" to "https://espanol.focustaiwan.tw/news",
        "中央社 Focus Taiwan·西班牙文·世界" to "https://espanol.focustaiwan.tw/world",
        "中央社 Focus Taiwan·西班牙文·經濟" to "https://espanol.focustaiwan.tw/economy",
        "中央社 Focus Taiwan·西班牙文·科技" to "https://espanol.focustaiwan.tw/sci-tech",
        "中央社 Focus Taiwan·西班牙文·政治" to "https://espanol.focustaiwan.tw/politics",
        "中央社 Focus Taiwan·西班牙文·生活" to "https://espanol.focustaiwan.tw/living",
        "中央社 Focus Taiwan·西班牙文·文化" to "https://espanol.focustaiwan.tw/culture",
        "中央社 Focus Taiwan·西班牙文·運動" to "https://espanol.focustaiwan.tw/sports",
        "中央社 Focus Taiwan·西班牙文·司法社會" to "https://espanol.focustaiwan.tw/justice",
        "中央社 Focus Taiwan·西班牙文·新聞稿" to "https://espanol.focustaiwan.tw/ad",

        "中央通訊社·淨零碳排·首頁" to "https://netzero.cna.com.tw/",
        "中央通訊社·淨零碳排·碳交易" to "https://netzero.cna.com.tw/topic/4360/",
        "中央通訊社·淨零碳排·永續台灣" to "https://netzero.cna.com.tw/topic/4361/",
        "中央通訊社·淨零碳排·國際趨勢" to "https://netzero.cna.com.tw/topic/4362/",
        "中央通訊社·淨零碳排·碳盤查" to "https://netzero.cna.com.tw/topic/4363/",
        "中央通訊社·淨零碳排·小百科" to "https://netzero.cna.com.tw/list/dictionary/",
        "中央通訊社·好生活·首頁" to "https://howlife.cna.com.tw/",
        "中央通訊社·好生活·3C" to "https://howlife.cna.com.tw/3c",
        "中央通訊社·好生活·汽車" to "https://howlife.cna.com.tw/car",
        "中央通訊社·好生活·理財" to "https://howlife.cna.com.tw/financial",
        "中央通訊社·好生活·生活" to "https://howlife.cna.com.tw/life",
        "中央通訊社·好生活·地方" to "https://howlife.cna.com.tw/local",
        "中央通訊社·文化+" to "https://www.cna.com.tw/culture/",
        "中央通訊社·全球中央" to "https://newsworld.com.tw/",
        "中央通訊社·全球中央·封面故事" to "https://newsworld.com.tw/list/4906/",
        "中央通訊社·全球中央·財經焦點" to "https://newsworld.com.tw/list/4907/",
        "中央通訊社·全球中央·開箱地球村" to "https://newsworld.com.tw/list/4908/",
        "中央通訊社·全球中央·旅遊新視界" to "https://newsworld.com.tw/list/4909/",
        "中央通訊社·全球中央·行走台灣" to "https://newsworld.com.tw/list/5077/",
        "中央通訊社·全球中央·名家視角" to "https://newsworld.com.tw/list/4911/",
        "中央通訊社·全球中央·品牌敘事" to "https://newsworld.com.tw/list/4912/",
        "中央通訊社·全球中央·新趨勢" to "https://newsworld.com.tw/list/4913/",
        "中央通訊社·全球中央·Newsworld" to "https://newsworld.com.tw/list/5132/",
        "中央通訊社·全球中央·住台代表趣" to "https://newsworld.com.tw/list/5023/",
        "中央通訊社·全球中央·雙語文章" to "https://newsworld.com.tw/list/4910/",

        "中央社訊息平台·中文稿" to "https://www.cna.com.tw/postwrite/chinese",
        "中央社訊息平台·英文稿" to "https://www.cna.com.tw/postwrite/english",
        "中央社訊息平台·電信" to "https://www.cna.com.tw/postwrite/tele",
        "中央社財經訊息平台·首頁" to "https://www.cna.com.tw/business/",
        "中央社財經訊息平台·中文稿" to "https://www.cna.com.tw/business/chinese",
        "中央社財經訊息平台·英文稿" to "https://www.cna.com.tw/business/english",
        "中央社財經訊息平台·徵才" to "https://www.cna.com.tw/business/recruitment",
        "中央社知訊台·中文稿" to "https://www.cna.com.tw/information/",
        "中央社知訊台·英文稿" to "https://www.cna.com.tw/information/english",
        "中央通訊社·新聞專題·總覽" to "https://www.cna.com.tw/topic/newstopic.aspx",
        "中央通訊社·新聞專題·媒體識讀" to "https://www.cna.com.tw/topic/newstopic/4374.aspx",
        "中央通訊社·新聞專題·AI淨零" to "https://www.cna.com.tw/topic/newstopic/4724.aspx",
        "中央通訊社·新聞專題·特派看世界" to "https://www.cna.com.tw/topic/newstopic/4215.aspx",
        "中央通訊社·新聞專題·解釋性新聞" to "https://www.cna.com.tw/topic/newstopic/4478.aspx",
        "中央通訊社·新聞專題·新聞圖表" to "https://www.cna.com.tw/topic/newstopic/4479.aspx",
        "中央通訊社·新聞專題·好POD" to "https://www.cna.com.tw/topic/newstopic/3603.aspx",
        "中央通訊社·新聞專題·東協財經" to "https://www.cna.com.tw/topic/newstopic/4804.aspx",
        "中央通訊社·新聞專題·列表" to "https://www.cna.com.tw/list/newstopic.aspx",
        "中央通訊社·文化專題·213" to "https://www.cna.com.tw/culture/topic/213",
        "中央通訊社·文化專題·214" to "https://www.cna.com.tw/culture/topic/214",
        "中央社公開資訊" to "https://www.cna.com.tw/about/open.aspx"
    )

    val publicIndexUrls = publicIndexPages.map { it.second }
    val allSources = sources + atomFeeds + podcastSources + videoIndexPages + publicIndexPages +
        listOf("中央通訊社·全站文章索引（Google News Sitemap）" to googleNewsSitemap)

    fun fetchPodcastFeed(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.useCaches = false
        connection.connectTimeout = 15000
        connection.readTimeout = 25000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
        connection.setRequestProperty("Pragma", "no-cache")
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.32 Android")
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException(sourceName + " HTTP " + responseCode)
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
                            if (parser.name.equals("item", ignoreCase = true)) {
                                current = mutableMapOf()
                            } else if (current != null) {
                                val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                                if (tag in setOf("title", "pubdate", "guid")) {
                                    current[tag] = parser.nextText().trim()
                                }
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val value = parser.text.orEmpty().trim()
                            if (current != null && value.startsWith("https://open.firstory.fm/story/")) {
                                current["link"] = value
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.equals("item", ignoreCase = true)) {
                                current?.let { fields ->
                                    val title = cleanPodcastTitle(fields["title"].orEmpty())
                                    val guid = fields["guid"].orEmpty().trim()
                                    val link = normalizePodcastUrl(fields["link"].orEmpty())
                                        .ifBlank { normalizePodcastUrl("https://open.firstory.fm/story/" + guid) }
                                    val publishedAt = parseFlexibleDate(fields["pubdate"].orEmpty())
                                    if (title.isNotBlank() && link.isNotBlank()) {
                                        results[link] = CentralNewsItem(title, link, "", publishedAt)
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

    private fun cleanPodcastTitle(value: String): String {
        return value.replace("&lt;![CDATA[", "")
            .replace("]]&gt;", "")
            .replace("<![CDATA[", "")
            .replace("]]>", "")
            .trim()
    }

    private fun normalizePodcastUrl(value: String): String {
        if (value.isBlank()) return ""
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        if (uri.scheme != "https" || uri.host?.lowercase(Locale.ROOT) != "open.firstory.fm") return ""
        if (!uri.path.orEmpty().startsWith("/story/")) return ""
        return uri.toASCIIString()
    }

    fun fetchPublicIndex(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val document = Jsoup.connect(sourceUrl)
            .userAgent("ATLAS-OSINT/0.32 Android")
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
            .timeout(20000)
            .followRedirects(true)
            .get()

        val results = LinkedHashMap<String, CentralNewsItem>()
        for (anchor in document.select("a[href]")) {
            val link = normalizePublicIndexUrl(anchor.absUrl("href"), sourceUrl)
            if (link.isBlank()) continue

            val title = anchor.selectFirst("h1, h2, h3, h4, .itemTitle, .swiperTitle, .title, .nav-caption p, .key-link-text, .art-title, .feat-title, .h-card-title, .instant-text")
                ?.text()?.replace(Regex("\\s+"), " ")?.trim()
                .orEmpty()
                .ifBlank { anchor.attr("title").trim() }
                .ifBlank { anchor.text().replace(Regex("\\s+"), " ").trim() }
            if (title.length !in 5..260 || title in setOf("閱讀全文", "Read more", "更多")) continue

            val dateNode = anchor.selectFirst("time, .time, .date, .datetime, .publishTime, .publishDate, .key-link-date, .dateTime, .art-meta, .feat-meta, .h-card-date")
            val dateText = buildString {
                if (dateNode != null) {
                    append(dateNode.attr("datetime")).append(" ")
                    append(dateNode.text())
                }
                if (isBlank()) append(anchor.text())
            }
            var effectiveDateText = findDateText(dateText)
            var publishedAt = parseFlexibleDate(effectiveDateText)
            if (publishedAt <= 0L) {
                val parent = generateSequence(anchor as Element?) { it.parent() }
                    .drop(1)
                    .take(5)
                    .firstOrNull { node -> node.text().length <= 2200 && findDateText(node.text()).isNotBlank() }
                if (parent != null) {
                    effectiveDateText = findDateText(parent.text())
                    publishedAt = parseFlexibleDate(effectiveDateText)
                }
            }
            if (publishedAt <= 0L) publishedAt = parseDateFromLink(link)

            val item = CentralNewsItem(
                title = title,
                link = link,
                summary = "",
                publishedAt = publishedAt,
                hasPublishedTime = publishedAt > 0L && Regex("\\d{1,2}:\\d{2}").containsMatchIn(effectiveDateText)
            )
            val existing = results[link]
            if (existing == null || (existing.publishedAt <= 0L && item.publishedAt > 0L)) {
                results[link] = item
            }
        }
        return results.values.toList()
    }

    private fun normalizePublicIndexUrl(value: String, sourceUrl: String): String {
        if (value.isBlank()) return ""
        val uri = try { java.net.URI(value) } catch (_: Exception) { return "" }
        val source = try { java.net.URI(sourceUrl) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return ""
        val sourceHost = source.host?.lowercase(Locale.ROOT) ?: return ""
        val path = uri.path.orEmpty()
        val howLifeCrossHostArticle = sourceHost == "howlife.cna.com.tw" &&
            (host == "www.cna.com.tw" || host == "cna.com.tw") &&
            path.matches(Regex("^/news/[^/]+/\\d+\\.aspx$"))
        if (uri.scheme !in setOf("http", "https") || (host != sourceHost && !howLifeCrossHostArticle)) return ""
        if (path.isBlank()) return ""

        val allowed = when {
            howLifeCrossHostArticle -> true
            host == "www.cna.com.tw" -> {
                path.matches(Regex("^/postwrite/(chi|eng)/\\d+$")) ||
                path.matches(Regex("^/business/(chinese|english)/\\d+$")) ||
                path.matches(Regex("^/business/recruitment/\\d+$")) ||
                path.matches(Regex("^/information/(chinese|english)/\\d+$")) ||
                path.matches(Regex("^/news/[^/]+/\\d{12}\\.aspx$")) ||
                path.matches(Regex("^/culture/article/[A-Za-z0-9_-]+$")) ||
                path.matches(Regex("^/(about/open\\.aspx|[^?]+\\.(pdf|docx?|xlsx?))$", RegexOption.IGNORE_CASE))
            }
            host.endsWith(".focustaiwan.tw") || host == "focustaiwan.tw" -> {
                path.matches(Regex("^/(politics|business|society|sci-tech|culture|sports|cross-strait|travel|entertainment-sport|recommend|column|talk|ad|photos|world|economy|living|justice|life|video)/[A-Za-z0-9_-]+/?$"))
            }
            host == "netzero.cna.com.tw" -> path.matches(Regex("^/(news/\\d+|dictionary/\\d+)/?$"))
            host == "howlife.cna.com.tw" -> path.matches(Regex("^/(3c|car|financial|life|local)/[A-Za-z0-9_-]+\\.aspx$"))
            host == "newsworld.com.tw" -> path.matches(Regex("^/article/\\d{8}n\\d+/?$"))
            else -> false
        }
        if (!allowed) return ""
        return uri.toASCIIString().let { link ->
            if (link.startsWith("http://", ignoreCase = true)) "https://" + link.substringAfter("://") else link
        }
    }

    private fun findDateText(value: String): String {
        val patterns = listOf(
            Regex("\\d{4}[/-]\\d{1,2}[/-]\\d{1,2}(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?(?:\\s*(?:AM|PM))?", RegexOption.IGNORE_CASE),
            Regex("\\d{1,2}/\\d{1,2}/\\d{4}(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s*(?:AM|PM)?)?", RegexOption.IGNORE_CASE),
            Regex("\\d{4}\\.\\d{1,2}\\.\\d{1,2}"),
            Regex("\\d{4}年\\d{1,2}月\\d{1,2}日(?:\\s*\\d{1,2}:\\d{2})?")
        )
        return patterns.firstNotNullOfOrNull { it.find(value)?.value }.orEmpty()
    }

    internal fun parseDateFromLink(value: String): Long {
        val path = try { java.net.URI(value).path.orEmpty() } catch (_: Exception) { return 0L }
        val dateId = Regex("20\\d{6}").find(path)?.value ?: return 0L
        val dateText = dateId.substring(0, 4) + "/" + dateId.substring(4, 6) + "/" + dateId.substring(6, 8)
        return parseFlexibleDate(dateText)
    }

    internal fun parseFlexibleDate(value: String): Long {
        if (value.isBlank()) return 0L
        val normalized = value.replace("上午", "AM").replace("下午", "PM")
            .replace(Regex("\\s+"), " ").trim()
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "MM/dd/yyyy hh:mm a",
            "MM/dd/yyyy h:mm a",
            "MM/dd/yyyy HH:mm",
            "MM/dd/yyyy",
            "dd/MM/yyyy HH:mm",
            "dd/MM/yyyy",
            "yyyy/MM/dd",
            "yyyy-MM-dd",
            "yyyy.MM.dd",
            "yyyy年M月d日 HH:mm",
            "yyyy年M月d日"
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

    fun fetchVideoIndex(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val document = Jsoup.connect(sourceUrl)
            .userAgent("ATLAS-OSINT/0.32 Android")
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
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
            val publishedAt = parseFlexibleDate(findDateText(dateText))
            val hasTime = Regex("\\d{1,2}:\\d{2}").containsMatchIn(dateText)
            val item = CentralNewsItem(title, link, "", publishedAt, hasTime && publishedAt > 0L)
            val existing = results[link]
            if (existing == null || (existing.publishedAt <= 0L && item.publishedAt > 0L)) results[link] = item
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

    fun fetchAtom(sourceName: String, sourceUrl: String): List<CentralNewsItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.useCaches = false
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
        connection.setRequestProperty("Pragma", "no-cache")
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.32 Android")
        connection.setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml, */*")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException(sourceName + " HTTP " + responseCode)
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
                            if (tag == "entry") current = mutableMapOf()
                            else if (current != null) {
                                when (tag) {
                                    "title", "summary", "published", "updated" -> current[tag] = parser.nextText().trim()
                                    "link" -> {
                                        val rel = parser.getAttributeValue(null, "rel")
                                        val href = parser.getAttributeValue(null, "href").orEmpty().trim()
                                        if (href.isNotBlank() && (rel.isNullOrBlank() || rel == "alternate")) current["link"] = href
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
                                    val publishedAt = parseFlexibleDate(date)
                                    if (title.isNotBlank() && link.isNotBlank()) {
                                        results[link] = CentralNewsItem(title, link, fields["summary"].orEmpty().take(700), publishedAt)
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
        val allowedHost = host == "cna.com.tw" || host == "www.cna.com.tw" ||
            host.endsWith(".cna.com.tw") || host == "focustaiwan.tw" || host.endsWith(".focustaiwan.tw")
        if (!allowedHost) return ""
        return uri.toASCIIString().let { link ->
            if (link.startsWith("http://", ignoreCase = true)) "https://" + link.substringAfter("://") else link
        }
    }
}
