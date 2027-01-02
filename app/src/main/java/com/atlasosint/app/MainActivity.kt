package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

private data class NewsFeed(val name: String, val url: String)

private const val JIMU_API_URL = "https://yth.ctdsb.net/amc/client/listContentByColumn"

private val NEWS_FEEDS = emptyList<NewsFeed>()

private data class NewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val sourceNames: Set<String>
)

private data class FeedResult(
    val feed: NewsFeed,
    val items: List<NewsItem>,
    val error: String? = null
)

class MainActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newFixedThreadPool(12)
    private lateinit var statusView: TextView
    private lateinit var refreshButton: Button
    private lateinit var listContainer: LinearLayout
    private var refreshing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        buildScreen()
        refreshNews()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshNews() }
        }
        header.addView(refreshButton)
        root.addView(header)
        statusView = TextView(this).apply {
            text = "打开时自动刷新"
            textSize = 11f
            setTextColor(0xFF738195.toInt())
            setPadding(dp(2), 0, 0, dp(5))
        }
        root.addView(statusView)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun refreshNews() {
        if (refreshing || isFinishing) return
        refreshing = true
        refreshButton.isEnabled = false
        refreshButton.text = "刷新中…"
        statusView.text = "正在刷新时间线…"
        executor.execute {
            val results = executor.invokeAll(NEWS_FEEDS.map { feed ->
                Callable {
                    try {
                        FeedResult(feed, downloadAndParse(feed))
                    } catch (error: Exception) {
                        FeedResult(feed, emptyList(), error.message ?: error.javaClass.simpleName)
                    }
                }
            }).map { it.get() }

            val successful = results.filter { it.error == null }
            val merged = results.flatMap { it.items }
                .groupBy { normalizeLink(it.link) }
                .values
                .map { duplicates ->
                    val first = duplicates.first()
                    first.copy(sourceNames = duplicates.flatMap { it.sourceNames }.toSet())
                }
                .sortedByDescending { it.publishedAt }

            mainHandler.post {
                if (!isFinishing) {
                    renderItems(merged.take(250))
                    val failed = results.filter { it.error != null }
                    statusView.text = "更新于 ${clockNow()} · ${merged.size} 条"
                    if (failed.isNotEmpty()) {
                        statusView.text = "${statusView.text} · ${failed.size} 个来源暂不可用"
                    }
                }
                finishRefresh()
            }
        }
    }

    private fun finishRefresh() {
        refreshing = false
        refreshButton.isEnabled = true
        refreshButton.text = "手动刷新"
    }

    private fun downloadAndParse(feed: NewsFeed): List<NewsItem> {
        if (feed.url == JIMU_API_URL) return downloadJimuNews(feed.name)
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 8000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.46 Android RSS Reader")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val raw = BufferedInputStream(connection.inputStream)
            val stream: InputStream = if (
                connection.contentEncoding.equals("gzip", ignoreCase = true)
            ) GZIPInputStream(raw) else raw
            return stream.use { parseRss(it, feed.name) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRss(input: InputStream, sourceName: String): List<NewsItem> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(input, null)
        val results = mutableListOf<NewsItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                (parser.name.equals("item", true) || parser.name.equals("entry", true))) {
                val itemTag = parser.name
                var title = ""
                var link = ""
                var description = ""
                var pubDate = ""
                var itemEvent = parser.next()
                while (!(itemEvent == XmlPullParser.END_TAG && parser.name.equals(itemTag, true))) {
                    if (itemEvent == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                    link = href.trim()
                                    if (parser.next() == XmlPullParser.TEXT) parser.next()
                                } else {
                                    link = parser.nextText().trim()
                                }
                            }
                            "description", "summary", "content" -> {
                                val value = parser.nextText().trim()
                                if (description.isBlank()) description = value
                            }
                            "pubdate", "published", "updated", "date" -> {
                                val value = parser.nextText().trim()
                                if (pubDate.isBlank() || parser.name.equals("published", true)) pubDate = value
                            }
                        }
                    }
                    itemEvent = parser.next()
                    if (itemEvent == XmlPullParser.END_DOCUMENT) break
                }
                if (title.isNotBlank() && (link.startsWith("https://") || link.startsWith("http://"))) {
                    results.add(NewsItem(title, link, description, parseDate(pubDate), setOf(sourceName)))
                }
            }
            event = parser.next()
        }
        return results
    }


    private fun downloadJimuNews(sourceName: String): List<NewsItem> {
        val requestTime = System.currentTimeMillis()
        val firstHash = md5("hbrb-app-amc\$" + requestTime)
        val token = md5("h5Client-id\$" + firstHash + "\$" + requestTime)
        val body = "focusNo=5&publishFlag=1&pageNo=1&pageSize=20&column=1476"
        val connection = (URL(JIMU_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 8000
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
            val raw = connection.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
            val root = JSONObject(raw)
            if (root.optInt("suc") != 1) {
                throw IllegalStateException("极目新闻 API 返回失败")
            }
            val contentList = root.optJSONObject("data")?.optJSONArray("contentList")
                ?: return emptyList()
            val now = System.currentTimeMillis()
            val cutoff = now - 30L * 24L * 60L * 60L * 1000L
            val results = mutableListOf<NewsItem>()
            for (index in 0 until contentList.length()) {
                val item = contentList.optJSONObject(index) ?: continue
                val type = item.optInt("contentType")
                if (type !in setOf(5, 6, 9, 11)) continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val publishedText = item.optString("publishDetailedTime")
                    .ifBlank { item.optString("creationTime") }
                val publishedAt = try {
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                    }.parse(publishedText)?.time ?: 0L
                } catch (_: Exception) {
                    0L
                }
                if (publishedAt < cutoff) continue
                val contentId = item.optLong("contentId")
                val channelId = item.optInt("channelId", 1476)
                val creationMonth = item.optString("creationTime").take(7).replace("-", "")
                val rawLink = when (type) {
                    5, 6, 9, 11 -> if (contentId > 0L && creationMonth.length == 6) {
                        "/c${channelId}_${creationMonth}/${contentId}.html"
                    } else item.optString("shareUrl")
                    else -> item.optString("shareUrl")
                }
                val link = when {
                    rawLink.startsWith("https://") || rawLink.startsWith("http://") -> rawLink
                    rawLink.startsWith("/") -> "https://www.ctdsb.net$rawLink"
                    else -> ""
                }
                if (link.isBlank()) continue
                val summary = item.optString("summarySth")
                    .ifBlank { item.optString("summary") }
                    .ifBlank { item.optString("introduction") }
                val source = item.optString("source").ifBlank { sourceName }
                results.add(NewsItem(title, link, summary, publishedAt, setOf(source)))
            }
            return results
        } finally {
            connection.disconnect()
        }
    }

    private fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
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
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                val parsed = formatter.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try the next common RSS date format.
            }
        }
        return 0L
    }

    private fun renderItems(items: List<NewsItem>) {
        listContainer.removeAllViews()
        if (items.isEmpty()) {
            addText("当前没有可显示的新闻。请检查网络或稍后手动刷新。", 15f, 0xFF536477.toInt())
            return
        }
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF172333.toInt())
            })
            card.addView(TextView(this).apply {
                text = item.sourceNames.sorted().joinToString(" · ")
                textSize = 11f
                setTextColor(0xFF356B91.toInt())
                setPadding(0, dp(5), 0, dp(2))
            })
            card.addView(TextView(this).apply {
                text = if (item.publishedAt > 0L) formatDate(item.publishedAt) else "发布时间未提供"
                textSize = 11f
                setTextColor(0xFF738195.toInt())
                setPadding(0, dp(2), 0, dp(6))
            })
            if (item.summary.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = Html.fromHtml(item.summary, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                    textSize = 13f
                    setTextColor(0xFF46566A.toInt())
                    maxLines = 4
                })
            }
            card.setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
                } catch (_: Exception) {
                    statusView.text = "无法打开新闻链接"
                }
            }
            listContainer.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(9) })
        }
    }

    private fun addText(value: String, size: Float, color: Int) {
        listContainer.addView(TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(dp(4), dp(14), dp(4), dp(14))
        })
    }

    private fun formatDate(timestamp: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

    private fun clockNow(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}