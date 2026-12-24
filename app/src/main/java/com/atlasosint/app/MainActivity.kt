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
    private val configuredFeeds = (CentralNewsCollector.allSources + UNCollector.sources + UNCollector.rssSources + UNAdvancedCollector.sources).map { FeedSource(it.first, it.second) }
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
            text = "联合国中文站目录 + 九种语言新闻RSS + 数字图书馆OAI + UNdata统计目录 · 手动刷新"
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
        addMessage("联合国来源已纳入：中文官网全站索引及机构/新闻/文件目录；联合国新闻九种语言公开RSS；数字图书馆OAI-PMH公开记录（最近60天，最多12页）；UNdata SDMX数据流目录。统一手动刷新、去重、按可识别发布时间排序。仅采集无需登录即可访问的公开元数据与原文链接，不绕过访问控制。历史档案全量回溯、所有UN系统机构独立站点及各数据流观测值不等于已全部下载。")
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
        connection.readTimeout = 20000
        connection.useCaches = false
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.38 Android")
        connection.setRequestProperty("Accept", "application/atom+xml, application/rss+xml, application/xml, text/xml, */*")
        connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
        connection.setRequestProperty("Pragma", "no-cache")
        try {
            connection.inputStream.use { input ->
                val parser = android.util.Xml.newPullParser()
                parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, null)
                val results = mutableListOf<NewsItem>()
                var current: MutableMap<String, String>? = null
                var atomEntry = false
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        org.xmlpull.v1.XmlPullParser.START_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "item" || tag == "entry") {
                                current = mutableMapOf()
                                atomEntry = tag == "entry"
                            } else if (current != null) {
                                if (tag == "link" && atomEntry) {
                                    val rel = parser.getAttributeValue(null, "rel")
                                    val href = parser.getAttributeValue(null, "href").orEmpty().trim()
                                    if (href.isNotBlank() && (rel.isNullOrBlank() || rel == "alternate")) current["link"] = href
                                } else if (tag in setOf("title", "link", "description", "summary", "content", "pubdate", "published", "updated", "date", "guid")) {
                                    val value = parser.nextText().trim()
                                    if (value.isNotBlank()) current[tag] = value
                                }
                            }
                        }
                        org.xmlpull.v1.XmlPullParser.END_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "item" || tag == "entry") {
                                current?.let { fields ->
                                    val title = fields["title"].orEmpty().trim()
                                    val link = normalizeArticleLink(fields["link"].orEmpty().trim())
                                    val linkHost = Uri.parse(link).host?.lowercase(Locale.ROOT)
                                    val allowedCnaLink = !source.name.startsWith("中央通訊社") ||
                                        linkHost == "www.cna.com.tw" || linkHost == "cna.com.tw"
                                    val dateValue = listOf("published", "pubdate", "updated", "date").firstNotNullOfOrNull { key ->
                                        fields[key]?.takeIf { parseDate(it) > 0L }
                                    }.orEmpty()
                                    val summary = fields["description"] ?: fields["summary"] ?: fields["content"].orEmpty()
                                    if (title.isNotEmpty() && link.isNotEmpty() && allowedCnaLink) {
                                        results.add(NewsItem(source.name, title, link, summary, parseDate(dateValue)))
                                    }
                                }
                                current = null
                                atomEntry = false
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
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssZ",
            "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd"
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
