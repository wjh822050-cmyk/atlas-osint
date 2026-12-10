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
    // Keep database reads independent from slow RSS/network/model work.
    private val executor = Executors.newSingleThreadExecutor()
    private val databaseExecutor = Executors.newSingleThreadExecutor()
    private val semanticClassifierDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SemanticNewsClassifier(this)
    }
    private val semanticClassifier by semanticClassifierDelegate
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var statusView: TextView
    private lateinit var contentContainer: LinearLayout
    private lateinit var archiveDb: NewsArchiveDbHelper
    private lateinit var semanticClassifier: SemanticNewsClassifier
    @Volatile private var appIsForeground = false
    @Volatile private var foregroundGeneration = 0L
    @Volatile private var activeFeedConnection: HttpsURLConnection? = null
    private var categoryCounts: Map<String, Int> = emptyMap()
    private var selectedCategory: String? = null
    private var categoryOffset = 0
    private var categoryLoading = false
    private var loadMoreView: TextView? = null
    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史", "历史争议事件",
        "环境与气候", "健康与医学", "教育、文化与体育"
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
            text = "系统自动识别报道涉及的主题，并将每篇报道自动归入所有相关类别。"
            textSize = 13f
            setTextColor(Color.rgb(85, 98, 115))
            setPadding(0, 0, 0, 12)
        })

        statusView = TextView(this).apply {
            text = "正在准备多语言语义分类模型…"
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

        // Paint categories from the last saved snapshot immediately; never wait for SQLite.
        categoryCounts = readCachedCategoryCounts()
        renderCurrentScreen()
        databaseExecutor.execute {
            val counts = archiveDb.getCategoryCounts()
            cacheCategoryCounts(counts)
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
        val startupGeneration = ++foregroundGeneration
        // Refresh the small RSS feed first so the first launch is not blocked by
        // the one-time model download. New items are reclassified after the model loads.
        loadVoAFeed()
        executor.execute {
            if (!isCurrentForeground(startupGeneration)) return@execute
            // ONNX Runtime and tokenizer setup are deliberately deferred off the UI thread.
            semanticClassifier.resumeDownloads()
            if (!isCurrentForeground(startupGeneration)) {
                semanticClassifier.cancelActiveDownload()
                return@execute
            }
            val modelReady = try {
                if (!isCurrentForeground(startupGeneration)) {
                    throw InterruptedException("应用已离开前台，跳过模型初始化")
                }
                semanticClassifier.initialize(archiveDb.getCategoryCounts().keys)
                true
            } catch (_: Exception) {
                false
            }
            reclassifyArchive()
            val counts = archiveDb.getCategoryCounts()
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                categoryCounts = counts
                cacheCategoryCounts(counts)
                if (!modelReady) {
                    statusView.text =
                        "多语言模型暂不可用，当前使用本地基础分类规则；联网后会自动重试。"
                    renderCurrentScreen()
                } else {
                    statusView.text = "多语言语义分类模型已就绪。"
                    renderCurrentScreen()
                }
            }
        }
        mainHandler.removeCallbacks(autoRefreshRunnable)
        mainHandler.postDelayed(autoRefreshRunnable, AUTO_REFRESH_INTERVAL_MS)
    }

    override fun onStop() {
        foregroundGeneration++
        appIsForeground = false
        mainHandler.removeCallbacks(autoRefreshRunnable)
        activeFeedConnection?.disconnect()
        if (semanticClassifierDelegate.isInitialized()) semanticClassifier.cancelActiveDownload()
        super.onStop()
    }

    private fun isCurrentForeground(generation: Long): Boolean =
        appIsForeground && foregroundGeneration == generation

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
                val classifiedArticles = newArticles.map { article ->
                    if (!appIsForeground) return@execute
                    article.copy(categories = classifyArticle(article.title, article.summary))
                }
                if (!appIsForeground) return@execute
                archiveDb.saveArticles(classifiedArticles.map { article ->
                    ArchivedArticle(
                        title = article.title,
                        link = article.link,
                        publishedAt = article.publishedAt,
                        summary = article.summary,
                        categories = article.categories,
                        classificationVersion = if (semanticClassifier.isReady) {
                            semanticClassifier.classificationVersion
                        } else {
                            0
                        }
                    )
                })
                reclassifyArchive()
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed || !appIsForeground) return@post
                    val updatedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    categoryCounts = counts
                    cacheCategoryCounts(counts)
                    statusView.text = when {
                        semanticClassifier.isReady ->
                            "更新成功：检查 ${articles.size} 条，新归档 ${newArticles.size} 条；本机累计保存 ${totalArchived} 条（${updatedAt}）。"
                        semanticClassifier.hasCachedModelFiles ->
                            "新闻已更新；正在加载本地多语言语义模型（${updatedAt}）。"
                        else ->
                            "新闻已更新；首次准备多语言语义模型约需下载 135 MB（${updatedAt}）。"
                    }
                    renderCurrentScreen()
                }
            } catch (error: Exception) {
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                mainHandler.post {
                    if (isFinishing || isDestroyed || !appIsForeground) return@post
                    categoryCounts = counts
                    cacheCategoryCounts(counts)
                    statusView.text =
                        "本次更新失败：${error.message ?: "未知错误"}。本机仍保存 ${totalArchived} 条历史报道。"
                    renderCurrentScreen()
                }
            }
        }
    }

    private fun reclassifyArchive() {
        if (!appIsForeground || !semanticClassifier.isReady) return
        val version = semanticClassifier.classificationVersion
        while (appIsForeground) {
            val batch = archiveDb.getArticlesForReclassification(50, version)
            if (batch.isEmpty()) break
            val updated = mutableListOf<ArchivedArticle>()
            for (article in batch) {
                if (!appIsForeground) break
                updated += article.copy(
                    categories = classifyArticle(article.title, article.summary),
                    classificationVersion = version
                )
            }
            if (updated.isEmpty()) break
            archiveDb.saveArticles(updated)
            if (updated.size < batch.size) break
        }
    }

    private fun readCachedCategoryCounts(): Map<String, Int> {
        val snapshot = getSharedPreferences(CATEGORY_CACHE_PREFS, MODE_PRIVATE)
            .getString(CATEGORY_CACHE_KEY, null)
            ?: return categoryOrder.associateWith { 0 }
        val cached = snapshot.lineSequence().mapNotNull { line ->
            val separator = line.indexOf('\t')
            if (separator <= 0) null else {
                val name = line.substring(0, separator)
                val count = line.substring(separator + 1).toIntOrNull()
                if (name.isBlank() || count == null) null else name to count
            }
        }.toMap()
        return if (cached.isEmpty()) categoryOrder.associateWith { 0 } else cached
    }

    private fun cacheCategoryCounts(counts: Map<String, Int>) {
        val snapshot = counts.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        getSharedPreferences(CATEGORY_CACHE_PREFS, MODE_PRIVATE).edit()
            .putString(CATEGORY_CACHE_KEY, snapshot)
            .apply()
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
        val visibleCategories = categoryOrder + categoryCounts.keys.filterNot { it in categoryOrder }
        val orderedCategories = visibleCategories.sortedWith(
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
        databaseExecutor.execute {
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

    private fun extractTopicCategory(title: String): String? {
        var topic = title.trim()
            .substringBefore("：")
            .substringBefore(":")
            .replace(Regex("""^(突发|快讯|独家|最新消息|消息称|报道说)[：:，,\s]*"""), "")
            .replace(Regex("""[\[【（(].*?[\]】）)]"""), "")
        val actionWords = listOf(
            "重申", "宣布", "提出", "发表", "发布", "出台", "公布", "推动", "讨论", "警告", "呼吁", "支持",
            "反对", "批准", "通过", "签署", "启动", "加强", "扩大", "调整", "回应",
            "表示", "称", "指出", "认为", "会见", "访问", "承诺", "计划"
        )
        val action = actionWords.map { word -> topic.indexOf(word) to word }
            .filter { it.first >= 0 }
            .minByOrNull { it.first }
        if (action != null) topic = topic.substring(action.first + action.second.length)
        topic = topic
            .replace(Regex("""^(美国|中国|俄罗斯|乌克兰|英国|法国|德国|日本|韩国|一篇|一项|一份|一场|有关|关于)"""), "")
            .replace(Regex("""^[，。！？；：、\s]+"""), "")
            .replace(Regex("""(引发争议|引发关注|受到关注|作出回应)$"""), "")
            .trim()
        if (topic.length !in 3..22) return null
        if (topic in listOf("政策", "战略", "问题", "局势", "计划", "行动", "事件")) return null
        return topic
    }

    private fun fetchVoAArticles(): List<VoAArticle> {
        val connection = (URL(VOA_RSS_URL).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.9.0")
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

    private fun classifyArticle(title: String, summary: String): List<String> {
        if (semanticClassifier.isReady) {
            return try {
                semanticClassifier.classify(title, summary)
            } catch (_: Exception) {
                fallbackClassifyArticle(title, summary)
            }
        }
        return fallbackClassifyArticle(title, summary)
    }

    /**
     * Local multi-label fallback used only while the semantic model is unavailable.
     * It retains all independently matched categories rather than selecting one.
     */
    private fun fallbackClassifyArticle(title: String, summary: String): List<String> {
        val headline = title.lowercase(Locale.ROOT)
        val body = summary.lowercase(Locale.ROOT)
        val rules = linkedMapOf(
            "历史争议事件" to listOf("六四事件", "六四天安门", "六四屠杀", "八九民运", "天安门镇压", "1989年天安门"),
            "司法" to listOf("战争罪", "反人类罪", "国际刑事法院", "国际法院", "逮捕令", "司法调查", "起诉", "审判", "判决", "检察官", "法院", "法庭", "法律责任", "国际法", "war crime", "arrest warrant", "prosecutor", "trial", "court ruling"),
            "军事与安全" to listOf("防务", "国防", "军事", "军事部署", "防御体系", "第一岛链", "军事力量", "国防预算", "入侵", "侵略", "发动战争", "军事入侵", "武装入侵", "战争", "战事", "战场", "攻势", "空袭", "导弹袭击", "军队", "军事行动", "武装冲突", "defense", "military", "invasion", "invaded", "war", "airstrike", "missile strike"),
            "政治" to listOf("总统", "总理", "政府", "政策", "政策文件", "政策文稿", "政党", "选举", "大选", "议会", "国会", "内阁", "执政", "反对党", "政治", "白宫", "竞选", "president", "prime minister", "government policy", "election", "parliament", "congress", "political"),
            "国际关系" to listOf("亚太", "印太", "盟友", "伙伴关系", "地区安全", "联盟", "东盟", "外交", "外交部", "峰会", "双边关系", "外交关系", "国际谈判", "外交官", "大使", "联合国安理会", "制裁", "国际联盟", "indo-pacific", "asia-pacific", "diplomatic", "summit", "bilateral", "foreign ministers", "sanctions"),
            "经济与金融" to listOf("经济", "金融", "通货膨胀", "通胀", "利率", "央行", "股市", "股价", "贸易", "关税", "出口", "进口", "失业率", "就业数据", "财政预算", "经济增长", "economy", "inflation", "interest rates", "stock market", "tariff", "trade", "unemployment"),
            "科技与产业" to listOf("人工智能", "芯片", "半导体", "科技", "技术突破", "网络安全", "数据泄露", "软件", "机器人", "航天", "科学研究", "科研", "artificial intelligence", "semiconductor", "cybersecurity", "technology"),
            "社会与民生" to listOf("民众", "社会", "抗议", "示威", "罢工", "移民", "难民", "住房", "贫困", "人口", "社会保障", "公共交通", "犯罪", "社区", "protest", "demonstration", "immigration", "refugees", "cost of living"),
            "环境与气候" to listOf("气候变化", "全球变暖", "环境", "污染", "碳排放", "极端天气", "森林火灾", "生态", "可再生能源", "climate change", "global warming", "pollution", "wildfire"),
            "健康与医学" to listOf("疫情", "病毒", "疾病", "医疗", "医院", "疫苗", "公共卫生", "药物", "患者", "健康", "传染病", "pandemic", "virus", "vaccine", "public health", "hospital"),
            "教育、文化与体育" to listOf("学校", "大学", "教育", "学生", "教师", "课程", "电影", "音乐", "艺术", "文化", "奥运", "世界杯", "足球", "篮球", "体育", "运动员", "education", "university", "film", "culture", "olympics", "football"),
            "历史" to listOf("历史", "史料", "历史学家", "历史档案", "历史研究", "二战", "第二次世界大战", "冷战史", "古代史")
        )
        val matchedCategories = rules.mapNotNull { (category, keywords) ->
            var score = 0
            keywords.forEach { keyword ->
                if (headline.contains(keyword)) score += 3
                if (body.contains(keyword)) score += 1
            }
            if (score >= 2) category else null
        }
        // Keep every supported category. If none match, retain a topic-specific category;
        // never return an empty list or an "other"/"unclassified" bucket.
        return matchedCategories.ifEmpty {
            listOf(extractTopicCategory(title) ?: deriveDynamicCategory(title, summary))
        }.distinct()
    }

    private fun deriveDynamicCategory(title: String, summary: String): String {
        val cleanTitle = title
            .replace(Regex("""^(突发|快讯|独家|最新消息|消息称|报道说)[：:，,\s]*"""), "")
            .replace(Regex("""[\[【（(].*?[\]】）)]"""), "")
            .trim()
        val suffixes = listOf(
            "事件", "危机", "争端", "冲突", "协议", "法案", "政策", "计划", "倡议",
            "项目", "技术", "疾病", "病毒", "灾害", "行动", "调查", "丑闻", "事故",
            "运动", "抗议", "谈判", "选举", "会议", "改革", "禁令", "制裁", "袭击",
            "爆发", "峰会", "协议", "争议", "纠纷"
        )
        val ignoredStarts = listOf("有关", "关于", "最新", "国际社会", "多个国家", "美国政府", "中国政府")
        for (source in listOf(cleanTitle, summary)) {
            for (suffix in suffixes) {
                val end = source.indexOf(suffix)
                if (end < 2) continue
                val start = maxOf(0, end - 8)
                var candidate = source.substring(start, end + suffix.length)
                    .replace(Regex("""^[，。！？；：、\s]+"""), "")
                    .replace(Regex("""^(宣布|推出|通过|发生|出现|针对|有关|关于|将|对)"""), "")
                    .trim()
                ignoredStarts.forEach { ignored ->
                    if (candidate.startsWith(ignored) && candidate.length > ignored.length + 2) {
                        candidate = candidate.removePrefix(ignored)
                    }
                }
                if (candidate.length in 3..16 && candidate.any { it.isLetterOrDigit() }) {
                    return candidate
                }
            }
        }

        // If no event/topic suffix is present, use a compact subject phrase from the headline.
        val subject = cleanTitle
            .replace(Regex("""^(美国|中国|俄罗斯|乌克兰|欧洲|英国|法国|德国|日本|韩国)"""), "")
            .replace(Regex("""(表示|称|宣布|指出|认为|报道|消息|最新|将|正在|已经|可能|如何|为何)"""), "")
            .replace(Regex("""[^\p{IsHan}A-Za-z0-9·]"""), "")
            .take(10)
            .trim()
        if (subject.length >= 2) return subject
        val summarySubject = summary
            .replace(Regex("""[^\p{IsHan}A-Za-z0-9·]"""), "")
            .take(10)
            .trim()
        return if (summarySubject.length >= 2) summarySubject else cleanTitle.take(10).ifBlank { title.take(10) }
    }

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
        databaseExecutor.shutdownNow()
        if (semanticClassifierDelegate.isInitialized()) semanticClassifier.close()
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
        private const val CATEGORY_CACHE_PREFS = "atlas_startup_cache"
        private const val CATEGORY_CACHE_KEY = "category_counts_v1"
        private const val MAX_SUMMARY_LENGTH = 400
        private const val VOA_RSS_URL =
            "https://www.voachinese.com/api/zm_yql-vomx-tpeybti"
    }
}
