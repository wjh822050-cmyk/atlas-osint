package com.atlasosint.app

import android.net.Uri
import android.text.Html
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.CompletionService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.zip.GZIPInputStream

internal data class NewsFeedCollectionResult(
    val items: List<DataItem>,
    val successfulFeeds: Int,
    val failedFeeds: Int,
    val failureSamples: List<String>
)

private data class ParsedNews(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val source: String
)

private data class FeedOutcome(
    val feed: NewsFeed,
    val items: List<ParsedNews>,
    val error: String? = null
)

internal object NewsFeedCollector {
    private const val GLOBAL_CONCURRENCY = 8
    private const val PER_HOST_CONCURRENCY = 3
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_ITEMS_PER_FEED = 80
    private const val MAX_SUMMARY_CHARS = 900

    private val hostLimits = ConcurrentHashMap<String, Semaphore>()

    fun collect(
        onProgress: (batch: List<DataItem>, completed: Int, total: Int, foundItems: Int, failedFeeds: Int) -> Unit = { _, _, _, _, _ -> }
    ): NewsFeedCollectionResult {
        val feeds = NewsFeedCatalog.feeds
        val executor = Executors.newFixedThreadPool(GLOBAL_CONCURRENCY)
        val completion: CompletionService<FeedOutcome> = ExecutorCompletionService(executor)
        val allItems = mutableListOf<ParsedNews>()
        val failures = mutableListOf<String>()
        var successful = 0
        var completed = 0

        try {
            feeds.forEach { feed ->
                completion.submit(Callable {
                    try {
                        FeedOutcome(feed, downloadAndParse(feed))
                    } catch (error: Exception) {
                        FeedOutcome(feed, emptyList(), error.message ?: error.javaClass.simpleName)
                    }
                })
            }

            repeat(feeds.size) {
                val outcome = completion.take().get()
                completed++
                var batch = emptyList<DataItem>()
                if (outcome.error == null) {
                    successful++
                    val relevantItems = outcome.items.filter {
                        NewsFeedCatalog.isTaiwanStraitRelated(it.title, it.summary)
                    }
                    allItems.addAll(relevantItems)
                    batch = relevantItems.map { toDataItem(it) }
                } else {
                    failures.add(outcome.feed.name + "：" + outcome.error)
                }
                onProgress(batch, completed, feeds.size, allItems.size, failures.size)
            }
        } finally {
            executor.shutdownNow()
        }

        val merged = allItems
            .filter { it.title.isNotBlank() && it.link.startsWith("http") }
            .groupBy { normalizeLink(it.link) }
            .values
            .map { duplicates ->
                val first = duplicates.maxByOrNull { it.publishedAt } ?: duplicates.first()
                val sources = duplicates.map { it.source }.distinct().sorted()
                first.copy(source = sources.joinToString(" · "))
            }
            .sortedByDescending { it.publishedAt }
            .take(250)

        val data = merged.map { toDataItem(it) }

        return NewsFeedCollectionResult(
            items = data,
            successfulFeeds = successful,
            failedFeeds = failures.size,
            failureSamples = failures.take(6)
        )
    }

    private fun toDataItem(item: ParsedNews): DataItem {
        val canonical = normalizeLink(item.link)
        val summary = item.summary
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim() }
            .take(MAX_SUMMARY_CHARS)
        return DataItem(
            id = "news:" + sha256(canonical).take(32),
            title = item.title.take(240),
            domain = "新闻资讯",
            source = item.source,
            url = item.link,
            observedAt = item.publishedAt,
            detail = summary.ifBlank { "来源未提供摘要；请打开原文核验。" },
            quality = if (item.source.contains("Google News") || item.source.contains("RSSHub")) {
                "RSS/Atom聚合入口；保留原文链接，需回查发布机构"
            } else {
                "公开RSS/Atom或发布方公开接口；标题、摘要和时间来自来源响应"
            }
        )
    }

    private fun downloadAndParse(feed: NewsFeed): List<ParsedNews> {
        if (feed.url.contains("yth.ctdsb.net/amc/client/listContentByColumn")) {
            return downloadJimuNews(feed.name)
        }
        val host = URL(feed.url).host.lowercase(Locale.ROOT)
        val semaphore = hostLimits.getOrPut(host) { Semaphore(PER_HOST_CONCURRENCY) }
        semaphore.acquire()
        try {
            val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ATLAS-OSINT/0.54 Android RSS Collector")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                setRequestProperty("Accept-Encoding", "gzip")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val raw = connection.inputStream
                val stream: InputStream = if (connection.contentEncoding.equals("gzip", true)) GZIPInputStream(raw) else raw
                return stream.use { parseFeed(it, feed.name) }
            } finally {
                connection.disconnect()
            }
        } finally {
            semaphore.release()
        }
    }

    private fun parseFeed(input: InputStream, sourceName: String): List<ParsedNews> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        val result = mutableListOf<ParsedNews>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && result.size < MAX_ITEMS_PER_FEED) {
            if (event == XmlPullParser.START_TAG &&
                (parser.name.equals("item", true) || parser.name.equals("entry", true))
            ) {
                val itemTag = parser.name
                var title = ""
                var link = ""
                var summary = ""
                var date = ""
                var itemEvent = parser.next()
                while (!(itemEvent == XmlPullParser.END_TAG && parser.name.equals(itemTag, true))) {
                    if (itemEvent == XmlPullParser.END_DOCUMENT) break
                    if (itemEvent == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                    ?: parser.getAttributeValue("http://www.w3.org/1999/xlink", "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank()) {
                                    if (rel.isNullOrBlank() || rel == "alternate") link = href.trim()
                                } else {
                                    val textValue = readElementText(parser).trim()
                                    if (textValue.startsWith("http")) link = textValue
                                }
                            }
                            "description", "summary", "content", "encoded" -> {
                                val value = readElementText(parser).trim()
                                if (summary.isBlank() || value.length > summary.length) summary = value
                            }
                            "pubdate", "published", "updated", "date", "issued" -> {
                                val value = parser.nextText().trim()
                                if (date.isBlank() || parser.name.equals("published", true)) date = value
                            }
                            "guid", "id" -> {
                                val value = parser.nextText().trim()
                                if (link.isBlank() && value.startsWith("http")) link = value
                            }
                        }
                    }
                    itemEvent = parser.next()
                }
                if (title.isNotBlank() && link.startsWith("http")) {
                    result.add(ParsedNews(title, link, summary, parseDate(date), sourceName))
                }
            }
            event = parser.next()
        }
        if (result.isEmpty()) throw IllegalStateException("响应未解析出RSS/Atom新闻条目")
        return result
    }

    private fun readElementText(parser: XmlPullParser): String {
        val elementDepth = parser.depth
        val value = StringBuilder()
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == elementDepth)) {
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT || event == XmlPullParser.ENTITY_REF) {
                value.append(parser.text)
            }
            event = parser.next()
        }
        return value.toString()
    }

    private fun downloadJimuNews(sourceName: String): List<ParsedNews> {
        val requestTime = System.currentTimeMillis()
        val firstHash = md5("hbrb-app-amc\$" + requestTime)
        val token = md5("h5Client-id\$" + firstHash + "\$" + requestTime)
        val body = "focusNo=5&publishFlag=1&pageNo=1&pageSize=20&column=1476"
        val connection = (URL("https://yth.ctdsb.net/amc/client/listContentByColumn").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Referer", "https://www.ctdsb.net/")
            setRequestProperty("token", token)
            setRequestProperty("requestTime", requestTime.toString())
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("极目新闻 API HTTP $code")
            val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            if (root.optInt("suc") != 1) throw IllegalStateException("极目新闻 API 返回失败")
            val rows = root.optJSONObject("data")?.optJSONArray("contentList") ?: return emptyList()
            val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
            val result = mutableListOf<ParsedNews>()
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                if (item.optInt("contentType") !in setOf(5, 6, 9, 11)) continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val created = item.optString("creationTime")
                val published = item.optString("publishDetailedTime").ifBlank { created }
                val time = try {
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                    }.parse(published)?.time ?: 0L
                } catch (_: Exception) { 0L }
                if (time < cutoff) continue
                val contentId = item.optLong("contentId")
                val channelId = item.optInt("channelId", 1476)
                val month = created.take(7).replace("-", "")
                val rawLink = if (contentId > 0L && month.length == 6) {
                    "/c${channelId}_${month}/${contentId}.html"
                } else item.optString("shareUrl")
                val link = when {
                    rawLink.startsWith("http://") || rawLink.startsWith("https://") -> rawLink
                    rawLink.startsWith("/") -> "https://www.ctdsb.net$rawLink"
                    else -> ""
                }
                if (link.isBlank()) continue
                val summary = item.optString("summarySth")
                    .ifBlank { item.optString("summary") }
                    .ifBlank { item.optString("introduction") }
                result.add(ParsedNews(title, link, summary, time, item.optString("source").ifBlank { sourceName }))
            }
            return result
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeLink(link: String): String =
        Uri.parse(link).buildUpon().fragment(null).build().toString().trimEnd('/')

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        patterns.forEach { pattern ->
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) { }
        }
        return 0L
    }

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
}
