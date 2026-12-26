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
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

private const val SKY_NEWS_FEED = "https://feeds.skynews.com/feeds/rss/home.xml"

private data class NewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long
)

class MainActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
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
            setPadding(dp(16), dp(14), dp(16), dp(12))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
        })
        root.addView(TextView(this).apply {
            text = "SKY NEWS  ·  官方新闻源"
            textSize = 13f
            setTextColor(0xFF536477.toInt())
            setPadding(0, dp(5), 0, dp(12))
        })
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusView = TextView(this).apply {
            text = "准备刷新"
            textSize = 13f
            setTextColor(0xFF536477.toInt())
        }
        controls.addView(statusView, LinearLayout.LayoutParams(0, dp(48), 1f))
        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshNews() }
        }
        controls.addView(refreshButton)
        root.addView(controls)
        root.addView(TextView(this).apply {
            text = "按发布时间排序 · 最新在前"
            textSize = 12f
            setTextColor(0xFF68788A.toInt())
            setPadding(0, dp(2), 0, dp(10))
        })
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
        statusView.text = "正在获取 Sky News"
        executor.execute {
            try {
                val items = downloadAndParse().sortedByDescending { it.publishedAt }
                mainHandler.post {
                    if (!isFinishing) {
                        renderItems(items)
                        statusView.text = "刷新完成 · " + items.size + " 条 · " + clockNow()
                    }
                    finishRefresh()
                }
            } catch (error: Exception) {
                mainHandler.post {
                    if (!isFinishing) {
                        statusView.text = "刷新失败：" + (error.message ?: "网络或 RSS 解析错误")
                    }
                    finishRefresh()
                }
            }
        }
    }

    private fun finishRefresh() {
        refreshing = false
        refreshButton.isEnabled = true
        refreshButton.text = "手动刷新"
    }

    private fun downloadAndParse(): List<NewsItem> {
        val connection = (URL(SKY_NEWS_FEED).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 8000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.41 Android RSS Reader")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP " + code)
            val raw = BufferedInputStream(connection.inputStream)
            val stream: InputStream = if (
                connection.contentEncoding.equals("gzip", ignoreCase = true)
            ) GZIPInputStream(raw) else raw
            return stream.use { parseRss(it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRss(input: InputStream): List<NewsItem> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(input, null)
        val results = mutableListOf<NewsItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("item", true)) {
                var title = ""
                var link = ""
                var description = ""
                var pubDate = ""
                var itemEvent = parser.next()
                while (!(itemEvent == XmlPullParser.END_TAG && parser.name.equals("item", true))) {
                    if (itemEvent == XmlPullParser.START_TAG) {
                        when (parser.name.lowercase(Locale.ROOT)) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> link = parser.nextText().trim()
                            "description" -> description = parser.nextText().trim()
                            "pubdate" -> pubDate = parser.nextText().trim()
                        }
                    }
                    itemEvent = parser.next()
                    if (itemEvent == XmlPullParser.END_DOCUMENT) break
                }
                if (title.isNotBlank() && link.startsWith("https://")) {
                    results.add(NewsItem(title, link, description, parseDate(pubDate)))
                }
            }
            event = parser.next()
        }
        return results
    }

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
            addText("RSS 暂无可显示的新闻。可稍后手动刷新。", 15f, 0xFF536477.toInt())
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
                text = if (item.publishedAt > 0L) formatDate(item.publishedAt) else "发布时间未提供"
                textSize = 11f
                setTextColor(0xFF738195.toInt())
                setPadding(0, dp(5), 0, dp(6))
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
