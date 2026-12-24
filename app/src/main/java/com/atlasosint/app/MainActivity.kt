package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.util.Xml
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors

private data class FeedSource(val name: String, val url: String)
private data class NewsItem(
    val source: String,
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long
)

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val feedExecutor = Executors.newFixedThreadPool(5)

    private val opmlUrl = "https://www.people.com.cn/rss/opml.xml"
    private val fallbackFeeds = listOf(
        FeedSource("人民网·要闻快讯", "https://www.people.com.cn/rss/ywkx.xml"),
        FeedSource("人民网·时政", "https://www.people.com.cn/rss/politics.xml"),
        FeedSource("人民网·社会", "https://www.people.com.cn/rss/society.xml"),
        FeedSource("人民网·观点", "https://www.people.com.cn/rss/opinion.xml"),
        FeedSource("人民网·国际", "https://www.people.com.cn/rss/world.xml"),
        FeedSource("人民网·军事", "https://www.people.com.cn/rss/military.xml"),
        FeedSource("人民网·法治", "https://www.people.com.cn/rss/legal.xml"),
        FeedSource("人民网·海峡两岸", "https://www.people.com.cn/rss/haixia.xml"),
        FeedSource("人民网·环保", "https://www.people.com.cn/rss/env.xml")
    )

    // MOFCOM public-information feeds via the documented RSSHub government route.
    // The original articles remain on official mofcom.gov.cn pages.
    private val mofcomFeeds = listOf(
        FeedSource("商务部·新闻发布", "https://rsshub.app/gov/mofcom/article/xwfb"),
        FeedSource("商务部·政策发布", "https://rsshub.app/gov/mofcom/article/b"),
        FeedSource("商务部·政策解读", "https://rsshub.app/gov/mofcom/article/zcjd"),
        FeedSource("商务部·统计信息", "https://rsshub.app/gov/mofcom/article/tj"),
        FeedSource("商务部·国际经贸", "https://rsshub.app/gov/mofcom/article/ae"),
        FeedSource("商务部·驻外报道", "https://rsshub.app/gov/mofcom/article/zwbd")
    )

    private lateinit var timeline: LinearLayout
    private lateinit var status: TextView
    private lateinit var refreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 23f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "人民网及中国商务部公开信息 · 按发布时间排序 · 手动刷新"
            textSize = 15f
            setPadding(0, dp(3), 0, dp(8))
        })
        val sourceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sourceRow.addView(TextView(this).apply {
            text = "人民网 RSS + 商务部公开栏目"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        refreshButton = Button(this).apply {
            text = "刷新"
            setOnClickListener { loadFeeds() }
        }
        sourceRow.addView(refreshButton)
        root.addView(sourceRow)
        status = TextView(this).apply {
            text = "手动刷新 · 读取人民网目录并采集商务部公开栏目"
            textSize = 12f
            alpha = 0.7f
            setPadding(0, dp(2), 0, dp(8))
        }
        root.addView(status)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(timeline)
        root.addView(scroll)
        setContentView(root)
        addMessage("点击“刷新”后，先读取人民网官方 RSS/OPML 目录，自动发现可用频道并采集订阅内容。")
    }

    private fun loadFeeds() {
        refreshButton.isEnabled = false
        status.text = "正在读取人民网订阅目录…"
        executor.execute {
            try {
                val discovered = try { discoverFeeds() } catch (_: Exception) { emptyList<FeedSource>() }
                val sources = (discovered + fallbackFeeds + mofcomFeeds).distinctBy { it.url }
                if (sources.isEmpty()) throw IOException("未发现可用订阅源")
                runOnUiThread { status.text = "发现 " + sources.size + " 个订阅源，正在并行采集…" }

                val futures = feedExecutor.invokeAll(sources.map { source ->
                    Callable { source to fetchFeed(source) }
                })
                val combined = mutableListOf<NewsItem>()
                val errors = mutableListOf<String>()
                var successfulSources = 0
                futures.forEachIndexed { index, future ->
                    try {
                        val (_, items) = future.get()
                        successfulSources++
                        combined.addAll(items)
                    } catch (_: Exception) {
                        errors.add(sources[index].name)
                    }
                }
                if (successfulSources == 0) throw IOException("发现 " + sources.size + " 个源，但全部获取失败")
                val items = combined.distinctBy { it.link }.sortedByDescending { it.publishedAt }
                runOnUiThread {
                    render(items)
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    val partial = if (errors.isEmpty()) "" else " · " + errors.size + " 个源失败"
                    status.text = "刷新完成 · " + items.size + " 条 · 成功 " + successfulSources + "/" + sources.size + " 个源 · " + time + partial
                    refreshButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "获取失败：" + (error.message ?: "网络或来源暂不可用")
                    refreshButton.isEnabled = true
                    if (timeline.childCount == 0) addMessage("暂时无法获取人民网内容。请检查网络后手动重试。")
                }
            }
        }
    }

    private fun discoverFeeds(): List<FeedSource> {
        val connection = URL(opmlUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.24 Android")
        connection.setRequestProperty("Accept", "application/xml, text/xml, */*")
        try {
            connection.inputStream.use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val feeds = mutableListOf<FeedSource>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name.equals("outline", true)) {
                        val rawUrl = parser.getAttributeValue(null, "xmlUrl").orEmpty().trim()
                        if (rawUrl.isNotEmpty()) {
                            val normalized = normalizeFeedUrl(rawUrl)
                            if (normalized.isNotEmpty()) {
                                val title = parser.getAttributeValue(null, "title")
                                    ?: parser.getAttributeValue(null, "text")
                                    ?: "频道"
                                feeds.add(FeedSource("人民网·" + title, normalized))
                            }
                        }
                    }
                    event = parser.next()
                }
                return feeds.distinctBy { it.url }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeFeedUrl(value: String): String {
        return try {
            val uri = Uri.parse(value)
            val host = uri.host ?: return ""
            val allowedHost = host.equals("people.com.cn", true) ||
                host.endsWith(".people.com.cn", true) ||
                host.equals("mofcom.gov.cn", true) ||
                host.endsWith(".mofcom.gov.cn", true)
            if (!allowedHost) return ""
            if (!uri.path.orEmpty().endsWith(".xml", true)) return ""
            uri.buildUpon().scheme("https").build().toString()
        } catch (_: Exception) {
            ""
        }
    }

    private fun fetchFeed(source: FeedSource): List<NewsItem> {
        val connection = URL(source.url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.24 Android")
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        try {
            connection.inputStream.use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val results = mutableListOf<NewsItem>()
                var current: MutableMap<String, String>? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name.lowercase(Locale.ROOT)
                            if (tag == "item") current = mutableMapOf()
                            else if (current != null && tag in setOf("title", "link", "description", "pubdate", "guid")) {
                                current[tag] = parser.nextText().trim()
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name.equals("item", ignoreCase = true)) {
                                current?.let { fields ->
                                    val title = fields["title"].orEmpty().trim()
                                    val link = normalizeArticleLink(fields["link"].orEmpty().trim())
                                    if (title.isNotEmpty() && link.isNotEmpty()) {
                                        results.add(
                                            NewsItem(
                                                source.name,
                                                title,
                                                link,
                                                fields["description"].orEmpty(),
                                                parseDate(fields["pubdate"].orEmpty())
                                            )
                                        )
                                    }
                                }
                                current = null
                            }
                        }
                    }
                    event = parser.next()
                }
                return results.distinctBy { it.link }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeArticleLink(value: String): String {
        if (value.isBlank()) return ""
        val uri = Uri.parse(value)
        if (uri.scheme.equals("https", ignoreCase = true)) return value
        if (uri.scheme.equals("http", ignoreCase = true) &&
            (uri.host?.endsWith("people.com.cn", ignoreCase = true) == true ||
                uri.host?.endsWith("mofcom.gov.cn", ignoreCase = true) == true)
        ) {
            return uri.buildUpon().scheme("https").build().toString()
        }
        return ""
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm Z",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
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

    private fun render(items: List<NewsItem>) {
        timeline.removeAllViews()
        if (items.isEmpty()) {
            addMessage("来源已连接，但 RSS 暂无可显示条目。")
            return
        }
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(10), dp(2), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) }
            }
            card.addView(TextView(this).apply {
                text = if (item.publishedAt > 0)
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(item.publishedAt))
                else "发布时间未知"
                textSize = 11f
                alpha = 0.65f
            })
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, dp(4), 0, dp(3))
            })
            val plainSummary = item.summary
                .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
                .take(700)
            if (plainSummary.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = if (android.os.Build.VERSION.SDK_INT >= 24)
                        Html.fromHtml(plainSummary, Html.FROM_HTML_MODE_COMPACT)
                    else {
                        @Suppress("DEPRECATION")
                        Html.fromHtml(plainSummary)
                    }
                    textSize = 13f
                    alpha = 0.82f
                    maxLines = 4
                })
            }
            card.addView(TextView(this).apply {
                text = "${item.source}  ·  打开原文"
                textSize = 11f
                alpha = 0.65f
                setPadding(0, dp(5), 0, 0)
            })
            timeline.addView(card)
            timeline.addView(View(this).apply {
                setBackgroundColor(0x22000000)
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            })
        }
    }

    private fun addMessage(message: String) {
        timeline.removeAllViews()
        timeline.addView(TextView(this).apply {
            text = message
            textSize = 14f
            setPadding(0, dp(20), 0, dp(20))
        })
    }

    override fun onDestroy() {
        executor.shutdownNow()
        feedExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
