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

    // People's Daily RSS channels. Each endpoint is independently fetched and reported.
    private val feedSources = listOf(
        FeedSource("人民网·要闻快讯", "https://www.people.com.cn/rss/ywkx.xml"),
        FeedSource("人民网·时政", "https://www.people.com.cn/rss/politics.xml"),
        FeedSource("人民网·社会", "https://www.people.com.cn/rss/society.xml"),
        FeedSource("人民网·法治", "https://www.people.com.cn/rss/legal.xml"),
        FeedSource("人民网·国际", "https://www.people.com.cn/rss/world.xml"),
        FeedSource("人民网·台港澳", "https://www.people.com.cn/rss/haixia.xml"),
        FeedSource("人民网·军事", "https://www.people.com.cn/rss/military.xml")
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
            text = "按发布时间排序 · 手动刷新"
            textSize = 15f
            setPadding(0, dp(3), 0, dp(8))
        })
        val sourceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sourceRow.addView(TextView(this).apply {
            text = "人民网 RSS · 7 个栏目"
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
            text = "手动刷新 · RSS 栏目逐一采集 · 按发布时间排序"
            textSize = 12f
            alpha = 0.7f
            setPadding(0, dp(2), 0, dp(8))
        }
        root.addView(status)
        root.addView(TextView(this).apply {
            text = "已接入：要闻快讯、时政、社会、法治、国际、台港澳、军事。\n\n待建立专用采集器（不计入已接入）：\n• 人民网多语种站点及各语言版本\n• 视频、直播、音频及播客\n• 图片、图集、图表和专题页面\n• 各地方频道、垂直子站及专题栏目\n• 公开博客、论坛及可访问的互动内容\n\n待接入方式：公开网页分页采集、站点地图/栏目索引发现、页面结构化数据解析；遇到登录、验证码、访问限制时标记覆盖限制，不绕过。"
            textSize = 12f
            alpha = 0.78f
            setPadding(0, 0, 0, dp(10))
        })
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(timeline)
        root.addView(scroll)
        setContentView(root)
        addMessage("人民网 RSS 已配置 7 个栏目。点击刷新开始逐源采集；其他公开内容已列入待接入范围，尚未计为已覆盖。")
    }

    private fun loadFeeds() {
        if (feedSources.isEmpty()) {
            status.text = "没有已配置来源 · 未发起网络请求"
            addMessage("人民网 RSS 已配置 7 个栏目。正在检查刷新配置。")
            return
        }
        refreshButton.isEnabled = false
        status.text = "正在手动刷新…"
        executor.execute {
            try {
                val futures = feedExecutor.invokeAll(feedSources.map { source ->
                    Callable { source to fetchFeed(source) }
                })
                val combined = mutableListOf<NewsItem>()
                val errors = mutableListOf<String>()
                var successfulSources = 0
                futures.forEach { future ->
                    try {
                        val (_, items) = future.get()
                        successfulSources++
                        combined.addAll(items)
                    } catch (error: Exception) {
                        errors.add(error.cause?.message ?: error.message ?: "来源暂不可用")
                    }
                }
                if (successfulSources == 0) {
                    throw IOException(errors.firstOrNull() ?: "所有来源暂不可用")
                }
                val items = combined.distinctBy { it.link }.sortedByDescending { it.publishedAt }
                runOnUiThread {
                    render(items)
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    val partial = if (errors.isEmpty()) "" else " · ${errors.size} 个来源暂不可用"
                    status.text = "手动刷新完成 · ${items.size} 条 · 成功来源 ${successfulSources}/${feedSources.size} · ${time}${partial}"
                    refreshButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "获取失败：${error.message ?: "网络或来源暂不可用"}"
                    refreshButton.isEnabled = true
                    if (timeline.childCount == 0) addMessage("暂时无法获取内容。请检查网络后重试。")
                }
            }
        }
    }

    private fun fetchFeed(source: FeedSource): List<NewsItem> {
        val connection = URL(source.url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.22 Android")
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
            uri.host?.endsWith("people.com.cn", ignoreCase = true) == true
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
