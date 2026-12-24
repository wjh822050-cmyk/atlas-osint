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
import android.widget.ProgressBar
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
import java.util.concurrent.ExecutorCompletionService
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
    private val refreshCoordinator = Executors.newSingleThreadExecutor()
    private val configuredFeeds = (CentralNewsCollector.allSources + UNCollector.sources + UNCollector.rssSources + UNAdvancedCollector.sources)
        .map { FeedSource(it.first, it.second) }
        .distinctBy { it.url }
    private val feedExecutor = Executors.newFixedThreadPool(minOf(12, configuredFeeds.size.coerceAtLeast(1)))
    private lateinit var timeline: LinearLayout
    private lateinit var status: TextView
    private lateinit var refreshButton: Button
    private lateinit var progressBar: ProgressBar
    private val displayedLinks = mutableSetOf<String>()
    private var hasDisplayedArticles = false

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
            text = "就绪 · 点击刷新开始并行采集"
            textSize = 12f
            alpha = 0.8f
            setPadding(0, dp(2), 0, dp(4))
        }
        root.addView(status)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = configuredFeeds.size.coerceAtLeast(1)
            progress = 0
            visibility = View.GONE
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(4)))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(timeline)
        root.addView(scroll)
        setContentView(root)
        addMessage("已配置 ${configuredFeeds.size} 个公开信息来源。点击刷新后并行采集；每个来源完成即更新进度并展示新内容，历史内容保留在下方。")
    }

    private fun loadFeeds() {
        if (!refreshButton.isEnabled) return
        val sources = configuredFeeds
        if (sources.isEmpty()) {
            status.text = "来源列表为空 · 无内容可采集"
            return
        }

        refreshButton.isEnabled = false
        progressBar.visibility = View.VISIBLE
        progressBar.max = sources.size
        progressBar.progress = 0
        status.text = "正在启动刷新 · 0/${sources.size} 个来源"

        refreshCoordinator.execute {
            val completion = ExecutorCompletionService<Pair<FeedSource, List<NewsItem>>>(feedExecutor)
            sources.forEach { source ->
                completion.submit(Callable { source to fetchFeed(source) })
            }

            var completed = 0
            var successfulSources = 0
            var failedSources = 0
            var emptySources = 0
            var newItemsCount = 0

            while (completed < sources.size) {
                try {
                    val (source, items) = completion.take().get()
                    completed++
                    successfulSources++
                    if (items.isEmpty()) {
                        emptySources++
                    } else {
                        val uniqueItems = items.distinctBy { it.link }
                            .sortedByDescending { it.publishedAt }
                        val added = runOnUiThreadAndWait {
                            addNewItems(uniqueItems)
                        }
                        newItemsCount += added
                    }
                    val sourceStatus = if (items.isEmpty()) "${source.name}：0 条" else "${source.name}：获取 ${items.size} 条"
                    runOnUiThread {
                        progressBar.progress = completed
                        status.text = "刷新中 · $completed/${sources.size} 个来源 · 新增 $newItemsCount 条\n刚完成：$sourceStatus"
                    }
                } catch (error: Exception) {
                    completed++
                    failedSources++
                    val failedCount = failedSources
                    runOnUiThread {
                        progressBar.progress = completed
                        status.text = "刷新中 · $completed/${sources.size} 个来源 · 新增 $newItemsCount 条 · 失败 $failedCount 个"
                    }
                }
            }

            runOnUiThread {
                progressBar.progress = sources.size
                refreshButton.isEnabled = true
                val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                status.text = when {
                    successfulSources == 0 -> "刷新失败 · $failedSources/${sources.size} 个来源失败 · 历史内容已保留 · $time"
                    else -> "刷新完成 · 新增 $newItemsCount 条 · 成功 $successfulSources/${sources.size} 个来源 · 空结果 $emptySources · 失败 $failedSources · $time"
                }
            }
        }
    }

    // Wait only for the short UI insertion, so the coordinator can keep consuming completed sources.
    private fun runOnUiThreadAndWait(action: () -> Int): Int {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return action()
        val result = java.util.concurrent.atomic.AtomicInteger(0)
        val latch = java.util.concurrent.CountDownLatch(1)
        runOnUiThread {
            try {
                result.set(action())
            } finally {
                latch.countDown()
            }
        }
        latch.await()
        return result.get()
    }

    private fun addNewItems(items: List<NewsItem>): Int {
        if (items.isEmpty()) return 0
        if (!hasDisplayedArticles) {
            timeline.removeAllViews()
            hasDisplayedArticles = true
        }
        var added = 0
        // Insert oldest first so the newest item remains at the top.
        items.asReversed().forEach { item ->
            if (item.link.isBlank() || !displayedLinks.add(item.link)) return@forEach
            val card = createArticleCard(item)
            timeline.addView(card, 0)
            timeline.addView(View(this).apply {
                setBackgroundColor(0x22000000)
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            }, 1)
            added++
        }
        return added
    }

    private fun createArticleCard(item: NewsItem): View {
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
        return card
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

    private fun addMessage(message: String) {
        timeline.removeAllViews()
        timeline.addView(TextView(this).apply {
            text = message
            textSize = 14f
            setPadding(0, dp(20), 0, dp(20))
        })
    }

    override fun onDestroy() {
        refreshCoordinator.shutdownNow()
        feedExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
