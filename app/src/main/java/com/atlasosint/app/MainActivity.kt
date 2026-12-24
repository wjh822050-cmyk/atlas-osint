package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
    val publishedAt: Long,
    val hasPublishedTime: Boolean = true
)

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val feedExecutor = Executors.newFixedThreadPool(5)
    private val configuredFeeds = (CnnCollector.sources + CentralNewsCollector.allSources + UNCollector.sources + UNCollector.rssSources + UNAdvancedCollector.sources).map { FeedSource(it.first, it.second) }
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
            text = "公开信息采集底座 · 手动刷新"
            textSize = 15f
            setPadding(0, dp(3), 0, dp(8))
        })
        val sourceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sourceRow.addView(TextView(this).apply {
            text = "公开信息来源：" + configuredFeeds.size + " 个"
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
            text = "CNN国际版公开新闻索引 + 联合国多语种公开来源 + Digital Library + UNdata · 手动刷新"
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
        addMessage("CNN国际版：通过公开新闻索引查询近7天各主要栏目，只保留标题、发布时间和新闻索引入口，不抓取CNN文章正文、图片或视频。联合国来源：中文官网目录、九种语言新闻RSS、Digital Library OAI-PMH（最近60天、最多12页）及UNdata SDMX数据流目录。统一手动刷新、去重、按发布时间排序；不绕过登录、付费墙或访问限制。此接入不代表CNN全部历史内容或多媒体已完整收录。")
    }

    private fun loadFeeds() {
        refreshButton.isEnabled = false
        status.text = "正在检查来源配置…"
        executor.execute {
            try {
                val sources = configuredFeeds.distinctBy { it.url }
                if (sources.isEmpty()) {
                    runOnUiThread {
                        status.text = "来源列表为空 · 无内容可采集"
                        refreshButton.isEnabled = true
                        if (timeline.childCount == 0) addMessage("来源列表为空。刷新机制已保留，等待重新配置来源。")
                    }
                    return@execute
                }
                runOnUiThread { status.text = "发现 " + sources.size + " 个来源，正在并行采集…" }
                val futures = feedExecutor.invokeAll(sources.map { source ->
                    Callable { source to fetchFeed(source) }
                })
                val combined = mutableListOf<NewsItem>()
                val errors = mutableListOf<String>()
                var successfulSources = 0
                futures.forEachIndexed { index, future ->
                    try {
                        val (_, items) = future.get()
                        if (items.isEmpty()) {
                            errors.add(sources[index].name + "（0条，未确认采集成功）")
                        } else {
                            successfulSources++
                            combined.addAll(items)
                        }
                    } catch (error: Exception) {
                        errors.add(sources[index].name + "（请求或解析失败）")
                    }
                }
                if (successfulSources == 0 || combined.isEmpty()) {
                    throw java.io.IOException("本次没有任何来源采集到文章（" + sources.size + " 个来源均无有效结果）。旧时间线已保留，请检查网络或来源页面结构。")
                }
                val items = combined.distinctBy { it.link }.sortedByDescending { it.publishedAt }
                runOnUiThread {
                    render(items)
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    val partial = if (errors.isEmpty()) "" else " · " + errors.size + " 个来源无有效结果"
                    status.text = "刷新完成 · " + items.size + " 条 · 有效来源 " + successfulSources + "/" + sources.size + " · " + time + partial
                    refreshButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "采集未完成：" + (error.message ?: "网络或来源暂不可用")
                    refreshButton.isEnabled = true
                    if (timeline.childCount == 0) addMessage("本次没有采集到有效文章。请检查网络或来源页面结构后重试。")
                }
            }
        }
    }

    private fun fetchFeed(source: FeedSource): List<NewsItem> {
        if (CnnCollector.sources.any { it.second == source.url }) {
            return CnnCollector.fetch(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, "", item.publishedAt)
            }
        }
        if (UNCollector.sources.any { it.second == source.url }) {
            return UNCollector.fetch(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt, item.hasPublishedTime)
            }
        }
        if (UNAdvancedCollector.sources.any { it.second == source.url }) {
            return UNAdvancedCollector.fetch(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt, item.hasPublishedTime)
            }
        }
        if (source.url == CentralNewsCollector.googleNewsSitemap) {
            return CnaSitemapCollector.fetch(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt, item.hasPublishedTime)
            }
        }
        if (source.url == CentralNewsCollector.podcastFeed) {
            return CentralNewsCollector.fetchPodcastFeed(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, "", item.publishedAt)
            }
        }
        if (CentralNewsCollector.publicIndexUrls.contains(source.url)) {
            return CentralNewsCollector.fetchPublicIndex(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, "", item.publishedAt, item.hasPublishedTime)
            }
        }
        if (CentralNewsCollector.videoIndexUrls.contains(source.url)) {
            return CentralNewsCollector.fetchVideoIndex(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt, item.hasPublishedTime)
            }
        }
        if (CentralNewsCollector.atomFeedUrls.contains(source.url)) {
            return CentralNewsCollector.fetchAtom(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt)
            }
        }
        if (source.url.contains("mofcom.gov.cn/") || source.url.contains("data.mofcom.gov.cn/")) {
            return MofcomCollector.fetch(source.name, source.url).map { item ->
                NewsItem(source.name, item.title, item.link, item.summary, item.publishedAt, item.hasPublishedTime)
            }
        }
        val connection = URL(source.url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.37 Android")
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        try {
            connection.inputStream.use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val results = mutableListOf<NewsItem>()
                var current: MutableMap<String, String>? = null
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        org.xmlpull.v1.XmlPullParser.START_TAG -> {
                            val tag = parser.name.lowercase(Locale.ROOT)
                            if (tag == "item") current = mutableMapOf()
                            else if (current != null && tag in setOf("title", "link", "description", "pubdate", "guid")) {
                                current[tag] = parser.nextText().trim()
                            }
                        }
                        org.xmlpull.v1.XmlPullParser.END_TAG -> {
                            if (parser.name.equals("item", ignoreCase = true)) {
                                current?.let { fields ->
                                    val title = fields["title"].orEmpty().trim()
                                    val link = normalizeArticleLink(fields["link"].orEmpty().trim())
                                    val linkHost = Uri.parse(link).host?.lowercase(Locale.ROOT)
                                    val allowedCnaLink = !source.name.startsWith("中央通訊社") ||
                                        linkHost == "www.cna.com.tw" || linkHost == "cna.com.tw"
                                    if (title.isNotEmpty() && link.isNotEmpty() && allowedCnaLink) {
                                        results.add(NewsItem(source.name, title, link, fields["description"].orEmpty(), parseDate(fields["pubdate"].orEmpty())))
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
        if (uri.scheme.equals("http", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            return uri.buildUpon().scheme("https").build().toString()
        }
        return ""
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssXXX")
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
            addMessage("本次没有采集到有效文章。")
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
                text = if (item.publishedAt > 0) SimpleDateFormat(if (item.hasPublishedTime) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd", Locale.getDefault()).format(Date(item.publishedAt)) else "发布时间未知"
                textSize = 11f
                alpha = 0.65f
            })
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, dp(4), 0, dp(3))
            })
            val plainSummary = item.summary.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "").take(700)
            if (plainSummary.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = if (android.os.Build.VERSION.SDK_INT >= 24) Html.fromHtml(plainSummary, Html.FROM_HTML_MODE_COMPACT) else {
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
