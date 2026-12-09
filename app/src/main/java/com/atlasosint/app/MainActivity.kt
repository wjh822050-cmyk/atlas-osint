package com.atlasosint.app

import android.app.Activity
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
    private var categoryCounts: Map<String, Int> = emptyMap()
    private var selectedCategory: String? = null
    private var categoryOffset = 0
    private var categoryLoading = false
    private var loadMoreView: TextView? = null
    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史", "历史争议事件",
        "环境与气候", "健康与医学", "教育、文化与体育", "待判定"
    )

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed) {
                loadVoAFeed()
                mainHandler.postDelayed(this, AUTO_REFRESH_INTERVAL_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        archiveDb = NewsArchiveDbHelper(this)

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
            text = "来源：VOA 官方 RSS · 每 15 分钟检查一次（应用打开时）"
            textSize = 13f
            setTextColor(Color.rgb(91, 112, 132))
            setPadding(0, 0, 0, 8)
        }
        root.addView(source)

        root.addView(TextView(this).apply {
            text = "先选择新闻类别，再查看该类别下的报道。每篇报道可同时归入多个类别。"
            textSize = 13f
            setTextColor(Color.rgb(85, 98, 115))
            setPadding(0, 0, 0, 12)
        })

        statusView = TextView(this).apply {
            text = "准备读取新闻…"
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
        loadVoAFeed()
        mainHandler.removeCallbacks(autoRefreshRunnable)
        mainHandler.postDelayed(autoRefreshRunnable, AUTO_REFRESH_INTERVAL_MS)
    }

    override fun onStop() {
        mainHandler.removeCallbacks(autoRefreshRunnable)
        super.onStop()
    }

    private fun loadVoAFeed() {
        statusView.text = "正在检查 VOA 新闻更新…"
        executor.execute {
            try {
                val articles = fetchVoAArticles()
                val classifiedArticles = articles.map { article ->
                    article.copy(categories = classifyArticle(article.title, article.summary))
                }
                archiveDb.saveArticles(classifiedArticles.map { article ->
                    ArchivedArticle(
                        title = article.title,
                        link = article.link,
                        publishedAt = article.publishedAt,
                        summary = article.summary,
                        categories = article.categories
                    )
                })
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    val updatedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    categoryCounts = counts
                    statusView.text =
                        "更新成功：本次检查 ${articles.size} 条；本机累计保存 ${totalArchived} 条（${updatedAt}）。"
                    renderCurrentScreen()
                }
            } catch (error: Exception) {
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    categoryCounts = counts
                    statusView.text =
                        "本次更新失败：${error.message ?: "未知错误"}。本机仍保存 ${totalArchived} 条历史报道。"
                    renderCurrentScreen()
                }
            }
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
        categoryOrder.forEach { category ->
            val count = categoryCounts[category] ?: 0
            if (count == 0 && category != "待判定") return@forEach
            contentContainer.addView(TextView(this).apply {
                text = "$category     $count 篇报道   ›"; textSize = 18f
                setTextColor(categoryColor(category))
                setPadding(14, 18, 14, 18); isClickable = true
                setOnClickListener { selectedCategory = category; renderCurrentScreen() }
            })
            contentContainer.addView(TextView(this).apply { text = "────────────────────────"; textSize = 10f })
        }
        contentContainer.addView(TextView(this).apply {
            text = "点击类别名称，查看对应报道。应用打开时每 15 分钟检查一次新报道。"
            textSize = 12f
            setTextColor(Color.rgb(105, 117, 132))
            setPadding(0, 14, 0, 12)
        })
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
                if (isFinishing || isDestroyed || selectedCategory != category) return@post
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
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.link)))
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
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.5.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }

        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IOException("VOA RSS 返回 HTTP $responseCode")
            }
            return connection.inputStream.use { parseFeed(it) }
        } finally {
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
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                link = parser.getAttributeValue(null, "href")
                                    ?: parser.nextText().trim()
                            }
                            "pubdate", "published", "updated" ->
                                publishedAt = parser.nextText().trim()
                            "description", "summary", "content" -> {
                                val value = parser.nextText().trim()
                                if (value.isNotBlank() && value.length > summary.length) {
                                    summary = cleanFeedText(value)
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
                            articles.add(VoAArticle(title, link, publishedAt, summary))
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

    private fun cleanFeedText(raw: String): String {
        val plainText = Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
        return plainText.replace(Regex("\\s+"), " ").trim().take(MAX_SUMMARY_LENGTH)
    }

    /**
     * Multi-label topic classification based on the article headline and RSS summary.
     * These are transparent local rules, not a remote or generative AI service.
     */
    private fun classifyArticle(title: String, summary: String): List<String> {
        val text = "$title $summary".lowercase(Locale.ROOT)
        val categories = linkedSetOf<String>()

        val historicalControversy = matchesAny(
            text,
            "六四事件", "六四天安门", "六四屠杀", "八九民运",
            "天安门事件", "天安门镇压", "1989年天安门", "1989天安门"
        )
        if (historicalControversy) {
            categories.add("历史争议事件")
        } else if (matchesAny(
                text,
                "历史", "史料", "历史学家", "历史档案", "历史研究",
                "二战", "第二次世界大战", "冷战史", "古代史"
            )
        ) {
            categories.add("历史")
        }

        val invasionOrWar = matchesAny(
            text,
            "入侵", "侵略", "发动战争", "军事入侵", "武装入侵",
            "战争", "战事", "战场", "攻势", "空袭", "导弹袭击",
            "军队", "部队", "军事行动", "武装冲突", "乌克兰战争",
            "invasion", "invaded", "war", "airstrike", "missile strike"
        )
        if (invasionOrWar) {
            categories.add("军事与安全")
        }

        // The user's explicit example: an invasion report is filed under both
        // military/security and justice; legal proceedings are also detected below.
        val legalContext = matchesAny(
            text,
            "入侵", "侵略", "战争罪", "反人类罪", "国际刑事法院",
            "国际法院", "逮捕令", "司法调查", "起诉", "审判", "判决",
            "检察官", "法院", "法庭", "法律责任", "国际法",
            "war crime", "international criminal court", "arrest warrant",
            "prosecutor", "trial", "court ruling"
        )
        if (legalContext) {
            categories.add("司法")
        }

        if (!historicalControversy && matchesAny(
                text,
                "总统", "总理", "政府", "政策", "政策文件", "政策文稿",
                "政党", "选举", "大选", "议会", "国会", "内阁",
                "执政", "反对党", "政治", "白宫", "竞选",
                "president", "prime minister", "government policy", "election",
                "parliament", "congress", "political"
            )
        ) {
            categories.add("政治")
        }

        if (matchesAny(
                text,
                "外交", "外交部", "峰会", "双边关系", "外交关系",
                "国际谈判", "外交官", "大使", "联合国安理会",
                "制裁", "国际联盟", "diplomatic", "summit", "bilateral",
                "foreign ministers", "sanctions"
            )
        ) {
            categories.add("国际关系")
        }

        if (matchesAny(
                text,
                "经济", "金融", "通货膨胀", "通胀", "利率", "央行",
                "股市", "股价", "贸易", "关税", "出口", "进口",
                "失业率", "就业数据", "财政预算", "经济增长",
                "economy", "inflation", "interest rates", "stock market",
                "tariff", "trade", "unemployment"
            )
        ) {
            categories.add("经济与金融")
        }

        if (matchesAny(
                text,
                "人工智能", "芯片", "半导体", "科技", "技术突破",
                "网络安全", "数据泄露", "软件", "机器人", "航天",
                "科学研究", "科研", "ai", "artificial intelligence",
                "semiconductor", "cybersecurity", "technology"
            )
        ) {
            categories.add("科技与产业")
        }

        if (matchesAny(
                text,
                "民众", "社会", "抗议", "示威", "罢工", "移民",
                "难民", "住房", "贫困", "人口", "社会保障",
                "公共交通", "犯罪", "社区", "protest", "demonstration",
                "immigration", "refugees", "cost of living"
            )
        ) {
            categories.add("社会与民生")
        }

        if (matchesAny(
                text,
                "气候变化", "全球变暖", "环境", "污染", "碳排放",
                "极端天气", "森林火灾", "生态", "可再生能源",
                "climate change", "global warming", "pollution", "wildfire"
            )
        ) {
            categories.add("环境与气候")
        }

        if (matchesAny(
                text,
                "疫情", "病毒", "疾病", "医疗", "医院", "疫苗",
                "公共卫生", "药物", "患者", "健康", "传染病",
                "pandemic", "virus", "vaccine", "public health", "hospital"
            )
        ) {
            categories.add("健康与医学")
        }

        if (matchesAny(
                text,
                "学校", "大学", "教育", "学生", "教师", "课程",
                "电影", "音乐", "艺术", "文化", "奥运", "世界杯",
                "足球", "篮球", "体育", "运动员", "education",
                "university", "film", "culture", "olympics", "football"
            )
        ) {
            categories.add("教育、文化与体育")
        }

        if (categories.isEmpty()) {
            categories.add("待判定")
        }
        return categories.toList()
    }

    private fun matchesAny(text: String, vararg phrases: String): Boolean =
        phrases.any { phrase -> text.contains(phrase.lowercase(Locale.ROOT)) }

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
        "待判定" -> Color.rgb(112, 119, 128)
        else -> Color.rgb(55, 85, 120)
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
        val categories: List<String> = emptyList()
    )

    companion object {
        private const val AUTO_REFRESH_INTERVAL_MS = 15 * 60 * 1000L
        private const val CATEGORY_PAGE_SIZE = 50
        private const val MAX_SUMMARY_LENGTH = 400
        private const val VOA_RSS_URL =
            "https://www.voachinese.com/api/zm_yql-vomx-tpeybti"
    }
}
