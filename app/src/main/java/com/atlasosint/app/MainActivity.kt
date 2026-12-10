package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.util.Xml
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import org.xmlpull.v1.XmlPullParser

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var statusView: TextView
    private lateinit var contentContainer: LinearLayout
    private lateinit var archiveDb: NewsArchiveDbHelper
    @Volatile private var appIsForeground = false
    @Volatile private var activeFeedConnection: HttpsURLConnection? = null
    private var categoryCounts: Map<String, Int> = emptyMap()
    private var selectedCategory: String? = null
    private var categoryOffset = 0
    private var categoryLoading = false
    private var loadMoreView: TextView? = null
    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史", "历史争议事件",
        "环境与气候", "健康与医学", "教育、文化与体育",
        "能源与资源", "灾害与事故", "宗教与社会", "其他公共议题"
    )

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (appIsForeground && !isFinishing && !isDestroyed) {
                loadVoAFeed()
                if (appIsForeground && !isFinishing && !isDestroyed) {
                    mainHandler.postDelayed(this, AUTO_REFRESH_INTERVAL_MS)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        File(filesDir, "semantic-model").deleteRecursively()
        archiveDb = NewsArchiveDbHelper(this)
        NewsRefreshScheduler.schedule(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }

        val heading = TextView(this).apply {
            text = "美国之音中文网"
            textSize = 24f
            setTextColor(Color.rgb(28, 72, 125))
            setPadding(0, 0, 0, 8)
        }
        root.addView(heading)

        val source = TextView(this).apply {
            text = "来源：VOA 官方 RSS · 前台定时检查 + 后台联网自动更新"
            textSize = 13f
            setTextColor(Color.rgb(91, 112, 132))
            setPadding(0, 0, 0, 8)
        }
        root.addView(source)

        root.addView(TextView(this).apply {
            text = "系统自动识别报道涉及的主题，并将每篇报道自动归入所有相关类别。"
            textSize = 13f
            setTextColor(Color.rgb(85, 98, 115))
            setPadding(0, 0, 0, 12)
        })

        statusView = TextView(this).apply {
            text = "正在准备本地规则分类…"
            textSize = 15f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(0, 0, 0, 16)
        }
        root.addView(statusView)

        contentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scrollView = ScrollView(this).apply { addView(contentContainer) }
        root.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        executor.execute {
            val counts = archiveDb.getCategoryCounts()
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                categoryCounts = counts
                renderCurrentScreen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appIsForeground = true
        loadVoAFeed()
        executor.execute {
            reclassifyArchive()
            val counts = archiveDb.getCategoryCounts()
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                categoryCounts = counts
                statusView.text = "本地规则分类已启用：无需下载或运行 AI 模型。"
                renderCurrentScreen()
            }
        }
        mainHandler.removeCallbacks(autoRefreshRunnable)
        mainHandler.postDelayed(autoRefreshRunnable, AUTO_REFRESH_INTERVAL_MS)
    }

    override fun onStop() {
        appIsForeground = false
        mainHandler.removeCallbacks(autoRefreshRunnable)
        activeFeedConnection?.disconnect()
        super.onStop()
    }

    private fun loadVoAFeed() {
        if (!appIsForeground) return
        statusView.text = "正在检查 VOA 新闻更新…"
        executor.execute {
            if (!appIsForeground) return@execute
            try {
                val articles = fetchVoAArticles()
                if (!appIsForeground) return@execute
                val knownLinks = archiveDb.getKnownArticleLinks(articles.map { it.link })
                val newArticles = articles.filterNot { it.link in knownLinks }
                val knownCategories = archiveDb.getCategoryCounts().keys
                val classifiedArticles = newArticles.map { article ->
                    if (!appIsForeground) return@execute
                    article.copy(categories = classifyArticle(article.title, article.summary, knownCategories, article.content))
                }
                if (!appIsForeground) return@execute
                archiveDb.saveArticles(classifiedArticles.map { article ->
                    ArchivedArticle(
                        title = article.title,
                        link = article.link,
                        publishedAt = article.publishedAt,
                        summary = article.summary,
                        categories = article.categories,
                        classificationVersion = RULE_CLASSIFICATION_VERSION,
                        content = article.content
                    )
                })
                reclassifyArchive()
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed || !appIsForeground) return@post
                    val updatedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    categoryCounts = counts
                    statusView.text =
                        "更新成功：检查 ${articles.size} 条，新归档 ${newArticles.size} 条；本机累计保存 ${totalArchived} 条（${updatedAt}）。本地规则分类已启用。"
                    renderCurrentScreen()
                }
            } catch (error: Exception) {
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed || !appIsForeground) return@post
                    categoryCounts = counts
                    statusView.text =
                        "本次更新失败：${error.message ?: "未知错误"}。本机仍保存 ${totalArchived} 条历史报道。"
                    renderCurrentScreen()
                }
            }
        }
    }

    private fun reclassifyArchive() {
        if (!appIsForeground) return
        val version = RULE_CLASSIFICATION_VERSION
        while (appIsForeground) {
            val batch = archiveDb.getArticlesForReclassification(50, version)
            if (batch.isEmpty()) break
            val knownCategories = archiveDb.getCategoryCounts().keys
            val updated = mutableListOf<ArchivedArticle>()
            for (article in batch) {
                if (!appIsForeground) break
                updated += article.copy(
                    categories = classifyArticle(article.title, article.summary, knownCategories, article.content),
                    classificationVersion = version
                )
            }
            if (updated.isEmpty()) break
            archiveDb.saveArticles(updated)
            if (updated.size < batch.size) break
        }
    }

    private fun renderCurrentScreen() {
        contentContainer.removeAllViews()
        val category = selectedCategory
        if (category == null) renderCategoryHome() else renderCategoryArticles(category)
    }

    private fun renderCategoryHome() {
        contentContainer.addView(TextView(this).apply {
            text = "新闻类别"; textSize = 21f
            setTextColor(Color.rgb(28, 72, 125))
            setPadding(0, 8, 0, 12)
        })
        val orderedCategories = categoryCounts.keys.sortedWith(
            compareBy<String> {
                val index = categoryOrder.indexOf(it)
                if (index < 0) Int.MAX_VALUE else index
            }.thenBy { it }
        )
        orderedCategories.forEach { category ->
            val count = categoryCounts[category] ?: 0
            contentContainer.addView(TextView(this).apply {
                text = "$category     $count 篇报道   ›"; textSize = 18f
                setTextColor(categoryColor(category))
                setPadding(14, 18, 14, 18); isClickable = true
                setOnClickListener { selectedCategory = category; renderCurrentScreen() }
            })
            contentContainer.addView(TextView(this).apply { text = "────────────────────────"; textSize = 10f })
        }
    }

    private fun renderCategoryArticles(category: String) {
        categoryOffset = 0
        categoryLoading = false
        loadMoreView = null
        contentContainer.addView(TextView(this).apply {
            text = "‹ 返回全部类别"; textSize = 16f
            setTextColor(Color.rgb(30, 112, 170))
            setPadding(0, 8, 0, 18); isClickable = true
            setOnClickListener { selectedCategory = null; renderCurrentScreen() }
        })
        contentContainer.addView(TextView(this).apply {
            text = category; textSize = 22f
            setTextColor(categoryColor(category))
            setPadding(0, 0, 0, 6)
        })
        val count = categoryCounts[category] ?: 0
        contentContainer.addView(TextView(this).apply {
            text = "本机已保存 $count 篇报道"; textSize = 13f
            setTextColor(Color.rgb(104, 116, 130))
            setPadding(0, 0, 0, 12)
        })
        val loadingView = TextView(this).apply {
            text = "正在读取本地归档…"; textSize = 14f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(0, 18, 0, 18)
        }
        contentContainer.addView(loadingView)
        loadCategoryPage(category, 0, loadingView)
    }

    private fun loadCategoryPage(category: String, offset: Int, loadingView: TextView?) {
        if (categoryLoading) return
        categoryLoading = true
        executor.execute {
            val matches = archiveDb.getArticlesByCategory(category, CATEGORY_PAGE_SIZE, offset)
            mainHandler.post {
                categoryLoading = false
                if (isFinishing || isDestroyed || !appIsForeground || selectedCategory != category) return@post
                loadingView?.let { contentContainer.removeView(it) }
                loadMoreView?.let { contentContainer.removeView(it) }
                loadMoreView = null
                if (offset == 0 && matches.isEmpty()) {
                    contentContainer.addView(TextView(this).apply {
                        text = "目前没有归入此类别的报道。"; textSize = 15f
                        setPadding(0, 18, 0, 18)
                    })
                    return@post
                }
                matches.forEachIndexed { index, article ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 14, 0, 14)
                    }
                    row.addView(TextView(this).apply {
                        text = "${offset + index + 1}. ${article.title}"
                        textSize = 17f
                        setTextColor(Color.rgb(35, 91, 145))
                        isClickable = true
                        setOnClickListener {
                            executor.execute {
                                val savedBody = archiveDb.getArticleContent(article.link)
                                mainHandler.post {
                                    if (isFinishing || isDestroyed) return@post
                                    val localText = if (!savedBody.isNullOrBlank()) {
                                        "本地保存的报道内容：\n\n$savedBody"
                                    } else {
                                        "信息源没有提供可归档的完整正文。\n\n已保存摘要：\n${article.summary.ifBlank { "（无摘要）" }}"
                                    }
                                    AlertDialog.Builder(this@MainActivity)
                                        .setTitle(article.title)
                                        .setMessage(localText)
                                        .setPositiveButton("打开原文") { _, _ ->
                                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.link)))
                                        }
                                        .setNegativeButton("关闭", null)
                                        .show()
                                }
                            }
                        }
                    })
                    if (article.publishedAt.isNotBlank()) {
                        row.addView(TextView(this).apply {
                            text = article.publishedAt; textSize = 12f
                            setTextColor(Color.rgb(119, 128, 140))
                            setPadding(0, 5, 0, 0)
                        })
                    }
                    if (article.summary.isNotBlank()) {
                        row.addView(TextView(this).apply {
                            text = article.summary; textSize = 13f
                            setTextColor(Color.rgb(75, 86, 101))
                            setPadding(0, 7, 0, 0)
                        })
                    }
                    contentContainer.addView(row)
                    contentContainer.addView(TextView(this).apply {
                        text = "────────────────────────"; textSize = 10f
                    })
                }
                categoryOffset = offset + matches.size
                if (matches.size == CATEGORY_PAGE_SIZE) {
                    loadMoreView = TextView(this).apply {
                        text = "加载更多历史报道"; textSize = 15f
                        setPadding(0, 18, 0, 24); isClickable = true
                        setOnClickListener {
                            loadCategoryPage(category, categoryOffset, null)
                        }
                    }
                    loadMoreView?.let { contentContainer.addView(it) }
                }
            }
        }
    }

    private fun fetchVoAArticles(): List<VoAArticle> {
        val connection = (URL(VOA_RSS_URL).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.12.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }

        activeFeedConnection = connection
        try {
            if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IOException("VOA RSS 返回 HTTP $responseCode")
            }
            return connection.inputStream.use { parseFeed(it) }
        } finally {
            activeFeedConnection = null
            connection.disconnect()
        }
    }

    private fun parseFeed(input: java.io.InputStream): List<VoAArticle> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, null)
        }
        val articles = mutableListOf<VoAArticle>()
        var insideEntry = false
        var title = ""
        var link = ""
        var publishedAt = ""
        var summary = ""
        var content = ""

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (tag == "item" || tag == "entry") {
                        insideEntry = true
                        title = ""
                        link = ""
                        publishedAt = ""
                        summary = ""
                        content = ""
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                link = parser.getAttributeValue(null, "href")
                                    ?: parser.nextText().trim()
                            }
                            "pubdate", "published", "updated" ->
                                publishedAt = parser.nextText().trim()
                            "description", "summary", "content", "encoded" -> {
                                val value = parser.nextText().trim()
                                if (value.isNotBlank()) {
                                    val plainBody = cleanArticleBody(value)
                                    if (plainBody.length > content.length) content = plainBody
                                    val plainSummary = cleanFeedText(value)
                                    if (plainSummary.length > summary.length) summary = plainSummary
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (insideEntry && (tag == "item" || tag == "entry")) {
                        val uri = Uri.parse(link)
                        val host = uri.host.orEmpty()
                        val isVoAUrl = host == "voachinese.com" || host.endsWith(".voachinese.com")
                        if (title.isNotBlank() && uri.scheme == "https" && isVoAUrl) {
                            articles.add(VoAArticle(title, link, publishedAt, summary, content = content))
                        }
                        insideEntry = false
                        if (articles.size >= 30) break
                    }
                }
            }
        }

        if (articles.isEmpty()) {
            throw IOException("RSS 中没有解析到有效的 VOA 新闻条目")
        }
        return articles
    }

    private fun cleanFeedText(raw: String): String = cleanArticleBody(raw).take(MAX_SUMMARY_LENGTH)

    private fun cleanArticleBody(raw: String): String {
        val plainText = Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
        return plainText.replace(Regex("\\s+"), " ").trim().take(MAX_ARTICLE_CONTENT_LENGTH)
    }

    private fun classifyArticle(
        title: String,
        summary: String,
        knownCategories: Collection<String>,
        content: String = ""
    ): List<String> = NewsClassifier.classifyArticle(title, summary, knownCategories, content)

    private fun categoryColor(category: String): Int = when (category) {
        "政治" -> Color.rgb(40, 91, 160)
        "军事与安全" -> Color.rgb(184, 75, 55)
        "司法" -> Color.rgb(117, 82, 155)
        "国际关系" -> Color.rgb(0, 126, 137)
        "经济与金融" -> Color.rgb(31, 132, 91)
        "科技与产业" -> Color.rgb(30, 125, 170)
        "社会与民生" -> Color.rgb(190, 116, 35)
        "历史" -> Color.rgb(135, 101, 62)
        "历史争议事件" -> Color.rgb(153, 66, 83)
        "环境与气候" -> Color.rgb(74, 133, 72)
        "健康与医学" -> Color.rgb(0, 133, 125)
        "教育、文化与体育" -> Color.rgb(112, 94, 170)
        else -> {
            val hue = Math.floorMod(category.hashCode(), 360).toFloat()
            Color.HSVToColor(floatArrayOf(hue, 0.48f, 0.68f))
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoRefreshRunnable)
        executor.shutdownNow()
        super.onDestroy()
    }

    private data class VoAArticle(
        val title: String,
        val link: String,
        val publishedAt: String,
        val summary: String = "",
        val categories: List<String> = emptyList(),
        val content: String = ""
    )

    companion object {
        private const val AUTO_REFRESH_INTERVAL_MS = 15 * 60 * 1000L
        private const val CATEGORY_PAGE_SIZE = 50
        private const val RULE_CLASSIFICATION_VERSION = 4
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_ARTICLE_CONTENT_LENGTH = 100_000
        private const val VOA_RSS_URL =
            "https://www.voachinese.com/api/zm_yql-vomx-tpeybti"
    }
}
