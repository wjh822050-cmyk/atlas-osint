package com.atlasosint.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/**
 * Public NTD source catalogue and resumable collector.
 *
 * WordPress REST pagination is used where available; RSS and public sitemaps
 * are fallbacks. Each run advances a persisted page cursor so historical
 * archives are backfilled over repeated refreshes instead of being silently
 * truncated to the first page.
 */
object NtdPublicSourceRepository {
    data class Source(val language: String, val label: String, val baseUrl: String, val prefixes: List<String> = listOf("")) {
        val key: String get() = language
    }

    val sources = listOf(
        Source("en", "NTD English", "https://www.ntd.com"),
        Source("zh", "新唐人中文", "https://www.ntdtv.com", listOf("/b5")),
        Source("fr", "NTD Français", "https://ntdtv.fr"),
        Source("ko", "NTD 한국어", "https://www.ntdtv.kr"),
        Source("ja", "NTD 日本語", "https://www.ntdtv.jp"),
        Source("ru", "NTD Русский", "https://ntdtv.ru"),
        Source("vi", "NTD Tiếng Việt", "https://www.ntdvn.com"),
        Source("he", "NTD עברית", "https://ntdtv.co.il"),
        Source("sv", "NTD Svenska", "https://www.ntdtv.se"),
        Source("id", "NTD Indonesia", "https://ntdindonesia.com")
    )

    private const val PREFS = "ntd_public_archive"
    private const val ITEMS = "items"
    private const val CURSORS = "page_cursors"
    private const val PAGES_PER_SOURCE_PER_RUN = 3
    private const val CONNECT_TIMEOUT = 10000
    private const val READ_TIMEOUT = 15000
    private val lock = Any()

    fun readSaved(context: Context): List<FeedItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                FeedItem(o.optString("id"), o.optString("account"), o.optString("title"),
                    o.optString("link"), o.optString("description"), o.optLong("publishedAt"))
                    .takeIf { NtdIntelligenceScope.isRelevant(it.title, it.description) }
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): RefreshResult = synchronized(lock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = readSaved(context)
        val merged = LinkedHashMap<String, FeedItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        val cursors = runCatching { JSONObject(prefs.getString(CURSORS, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val failures = mutableListOf<String>()
        var successfulSources = 0

        sources.forEach { source ->
            var found = 0
            var sourceSucceeded = false
            val startPage = cursors.optInt(source.key, 1).coerceAtLeast(1)
            for (offset in 0 until PAGES_PER_SOURCE_PER_RUN) {
                val page = startPage + offset
                val result = fetchWordPressPage(source, page)
                if (result != null) {
                    val relevant = result.items.filter { NtdIntelligenceScope.isRelevant(it.title, it.description) }
                    relevant.forEach { merged.putIfAbsent(it.id, it) }
                    found += relevant.size
                    sourceSucceeded = true
                    val next = if (page >= result.totalPages) 1 else page + 1
                    cursors.put(source.key, next)
                    if (result.items.isEmpty() || page >= result.totalPages) break
                } else {
                    if (offset == 0) {
                        val rssItems = fetchRss(source)
                        val relevantRss = rssItems.filter { NtdIntelligenceScope.isRelevant(it.title, it.description) }
                        relevantRss.forEach { merged.putIfAbsent(it.id, it) }
                        found += relevantRss.size
                        if (relevantRss.isNotEmpty()) sourceSucceeded = true
                        // Sitemap URLs alone do not provide enough evidence to qualify an item.
                        // Do not store slug-only archive entries as intelligence content.
                    }
                    break
                }
            }
            if (sourceSucceeded) successfulSources++ else failures += "${source.label}: REST/RSS/sitemap 均未取得条目"
        }

        val sorted = merged.values.sortedByDescending { it.publishedAt }
        val json = JSONArray()
        sorted.forEach { item ->
            json.put(JSONObject().apply {
                put("id", item.id); put("account", item.account); put("title", item.title)
                put("link", item.link); put("description", item.description); put("publishedAt", item.publishedAt)
            })
        }
        prefs.edit().putString(ITEMS, json.toString()).putString(CURSORS, cursors.toString()).apply()
        val added = (sorted.size - old.size).coerceAtLeast(0)
        val message = when {
            successfulSources == sources.size -> "NTD 已更新：${successfulSources}/${sources.size} 个语言站点"
            successfulSources > 0 -> "NTD 部分更新：${successfulSources}/${sources.size} 个语言站点；${failures.joinToString("；")}"
            else -> "NTD 本次采集失败；保留本地档案。"
        }
        RefreshResult(successfulSources > 0, added, message)
    }

    private data class PageResult(val items: List<FeedItem>, val totalPages: Int)

    private fun fetchWordPressPage(source: Source, page: Int): PageResult? {
        for (prefix in source.prefixes) {
            val endpoint = "${source.baseUrl}$prefix/wp-json/wp/v2/posts?per_page=100&page=$page&orderby=date&order=desc&_fields=id,date,link,title,excerpt,content"
            val response = request(endpoint) ?: continue
            try {
                val array = JSONArray(response.body)
                val items = (0 until array.length()).mapNotNull { i ->
                    val o = array.optJSONObject(i) ?: return@mapNotNull null
                    val title = htmlText(o.optJSONObject("title")?.optString("rendered").orEmpty())
                    val excerpt = htmlText(o.optJSONObject("excerpt")?.optString("rendered").orEmpty())
                    val body = htmlText(o.optJSONObject("content")?.optString("rendered").orEmpty())
                    val link = o.optString("link")
                    if (title.isBlank() || link.isBlank()) return@mapNotNull null
                    val date = parseDate(o.optString("date"))
                    FeedItem("ntd:${source.key}:${o.optString("id", link)}", source.label, title, link,
                        listOf(excerpt, body.take(12000)).filter { it.isNotBlank() }.joinToString("\n\n"), date)
                }
                val totalHeader = response.headers.entries.firstOrNull { it.key.equals("X-WP-TotalPages", ignoreCase = true) }?.value
                val total = totalHeader?.toIntOrNull() ?: page
                return PageResult(items, total.coerceAtLeast(page))
            } catch (_: Exception) { }
        }
        return null
    }

    private data class HttpResult(val body: String, val headers: Map<String, String>)

    private fun request(url: String): HttpResult? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ATLAS-OSINT/0.21.0 (public-source-collector)")
                setRequestProperty("Accept", "application/json, application/rss+xml, application/atom+xml, application/xml, text/xml, text/html")
            }
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val headers = connection.headerFields.mapNotNull { (name, values) ->
                name?.let { it to values.joinToString(",") }
            }.toMap()
            HttpResult(body, headers)
        } catch (_: Exception) { null } finally { connection?.disconnect() }
    }

    private fun fetchRss(source: Source): List<FeedItem> {
        val candidates = source.prefixes.flatMap { prefix ->
            listOf("${source.baseUrl}$prefix/feed/", "${source.baseUrl}$prefix/rss.xml", "${source.baseUrl}$prefix/rss")
        }
        for (endpoint in candidates) {
            val response = request(endpoint) ?: continue
            val parsed = parseXmlFeed(response.body, source)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseXmlFeed(xml: String, source: Source): List<FeedItem> = runCatching {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(xml.reader())
        val result = mutableListOf<FeedItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "entry")) {
                var title = ""; var link = ""; var id = ""; var summary = ""; var date = ""
                val endTag = parser.name
                var depth = 1
                while (depth > 0) {
                    when (parser.next()) {
                        XmlPullParser.START_TAG -> if (depth == 1) {
                            when (parser.name.lowercase(Locale.ROOT)) {
                                "title" -> title = parser.nextText()
                                "link" -> {
                                    link = parser.getAttributeValue(null, "href")?.takeIf { it.isNotBlank() } ?: parser.nextText()
                                }
                                "guid", "id" -> id = parser.nextText()
                                "description", "summary", "content" -> summary = parser.nextText()
                                "pubdate", "published", "updated" -> date = parser.nextText()
                                else -> { }
                            }
                        } else depth++
                        XmlPullParser.END_TAG -> { depth--; if (depth == 0 && parser.name != endTag) break }
                    }
                }
                if (title.isNotBlank() && link.isNotBlank()) {
                    result += FeedItem("ntd:${source.key}:${id.ifBlank { link }}", source.label, htmlText(title),
                        link, htmlText(summary), parseDate(date))
                }
            }
            event = parser.next()
        }
        result
    }.getOrDefault(emptyList())

    private fun fetchSitemapIndex(source: Source): List<FeedItem> {
        val candidates = listOf(
            source.baseUrl + "/wp-sitemap.xml",
            source.baseUrl + "/sitemap_index.xml",
            source.baseUrl + "/sitemap.xml",
            source.baseUrl + "/sitemap-index.xml"
        )
        for (endpoint in candidates) {
            val root = request(endpoint) ?: continue
            val locations = sitemapLocations(root.body)
            val pageLocations = linkedSetOf<String>()
            locations.forEach { location ->
                if (location.endsWith(".xml", ignoreCase = true)) {
                    request(location)?.body?.let { nested -> pageLocations.addAll(sitemapLocations(nested)) }
                } else {
                    pageLocations.add(location)
                }
            }
            val urls = pageLocations.filter {
                it.startsWith(source.baseUrl, ignoreCase = true) &&
                    !it.endsWith(".xml", ignoreCase = true) &&
                    !it.contains("/wp-content/") && !it.contains("/category/")
            }
            if (urls.isNotEmpty()) return urls.map { link ->
                val slug = link.trimEnd('/').substringAfterLast('/').replace('-', ' ').replace('_', ' ')
                FeedItem("ntd:" + source.key + ":sitemap:" + link, source.label, slug.replaceFirstChar { it.uppercase() },
                    link, "来自公开站点地图的历史档案索引；打开原始页面查看完整内容。", dateFromUrl(link))
            }
        }
        return emptyList()
    }

    private fun sitemapLocations(xml: String): List<String> =
        Regex("<loc>(.*?)</loc>", RegexOption.IGNORE_CASE).findAll(xml)
            .map { it.groupValues[1].replace("&amp;", "&").trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .toList()

    private fun htmlText(value: String): String = value
        .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#8217;", "’").replace("&#8216;", "‘").replace("&#8220;", "“").replace("&#8221;", "”")
        .replace(Regex("\\s+"), " ").trim()

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        return runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrElse {
            runCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrElse {
                runCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrElse { 0L }
            }
        }
    }

    private fun dateFromUrl(url: String): Long {
        val match = Regex("/(20\\d{2})/(\\d{1,2})/(\\d{1,2})/").find(url) ?: return 0L
        return runCatching {
            SimpleDateFormat("yyyy-M-d", Locale.US).parse("${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}")?.time ?: 0L
        }.getOrDefault(0L)
    }
}
