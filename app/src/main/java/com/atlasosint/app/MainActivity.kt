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
import android.text.InputType
import android.util.Xml
import android.widget.EditText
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
        "环境与气候", "健康与医学", "教育、文化与体育"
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
            text = "先选择新闻类别，再查看该类别下的报道。每篇报道只归入一个最匹配的类别。"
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
            reclassifyArchive()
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
                    article.copy(categories = listOf(classifyArticle(article.title, article.summary)))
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
                reclassifyArchive()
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

    private fun reclassifyArchive() {
        var offset = 0
        while (true) {
            val batch = archiveDb.getArticlesForReclassification(50, offset)
            if (batch.isEmpty()) break
            archiveDb.saveArticles(batch.map { article ->
                article.copy(
                    categories = listOf(classifyArticle(article.title, article.summary))
                )
            })
            offset += batch.size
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
        contentContainer.addView(TextView(this).apply {
            text = "＋ 新建类别"
            textSize = 15f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(14, 16, 14, 16)
            isClickable = true
            setOnClickListener { showCreateCategoryDialog(null) }
        })
        contentContainer.addView(TextView(this).apply {
            text = "系统会根据报道内容提供多个候选类别；你可以调整归属或新建类别。"
            textSize = 12f
            setTextColor(Color.rgb(105, 117, 132))
            setPadding(0, 8, 0, 12)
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
                    row.addView(TextView(this).apply {
                        text = "当前类别：$category   ·   调整分类"
                        textSize = 13f
                        setTextColor(Color.rgb(0, 121, 107))
                        setPadding(0, 9, 0, 0)
                        isClickable = true
                        setOnClickListener { showCategoryPicker(article) }
                    })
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

    private fun showCategoryPicker(article: ArchivedArticle) {
        val suggestions = suggestCategories(article.title, article.summary)
        val existing = categoryCounts.keys.sorted()
        val choices = (suggestions + existing).distinct().toMutableList()
        val options = choices.map {
            if (it in suggestions) "建议：$it" else "已有类别：$it"
        }.toMutableList()
        options.add("＋ 新建类别…")
        AlertDialog.Builder(this)
            .setTitle("选择报道归属")
            .setMessage(article.title)
            .setItems(options.toTypedArray()) { _, which ->
                if (which == options.lastIndex) {
                    showCreateCategoryDialog(article)
                } else {
                    assignArticleCategory(article, choices[which])
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showCreateCategoryDialog(article: ArchivedArticle?) {
        val input = EditText(this).apply {
            hint = "例如：亚太防务战略"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("创建报道类别")
            .setMessage("类别名称应概括报道主题，不要使用人物姓名或单一事件名称。")
            .setView(input)
            .setPositiveButton("创建并归类") { _, _ ->
                val category = input.text.toString().trim()
                if (category.isNotBlank()) {
                    if (article != null) {
                        assignArticleCategory(article, category)
                    } else {
                        executor.execute {
                            archiveDb.createCategory(category)
                            val counts = archiveDb.getCategoryCounts()
                            mainHandler.post {
                                if (isFinishing || isDestroyed) return@post
                                categoryCounts = counts
                                statusView.text = "已创建类别：$category"
                                renderCurrentScreen()
                            }
                        }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun assignArticleCategory(article: ArchivedArticle, category: String) {
        executor.execute {
            archiveDb.setArticleCategory(article.link, category)
            val counts = archiveDb.getCategoryCounts()
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                categoryCounts = counts
                statusView.text = "已将报道归入：$category"
                renderCurrentScreen()
            }
        }
    }

    private fun suggestCategories(title: String, summary: String): List<String> {
        val text = "$title $summary".lowercase(Locale.ROOT)
        val rules = linkedMapOf(
            "军事与安全" to listOf("防务", "国防", "军事", "军队", "军方", "战略", "部署", "武器", "导弹", "空袭", "战争", "冲突", "安全战略", "defense", "military", "security", "troops"),
            "国际关系" to listOf("亚太", "印太", "地区", "盟友", "外交", "双边", "国际", "峰会", "制裁", "谈判", "indo-pacific", "asia-pacific", "alliance", "diplomacy"),
            "政治" to listOf("政策", "政府", "总统", "国会", "议会", "选举", "执政", "白宫", "部长", "战略文件", "policy", "government", "president", "congress"),
            "司法" to listOf("法院", "法庭", "起诉", "审判", "判决", "检察官", "逮捕令", "战争罪", "国际法", "court", "trial", "prosecutor"),
            "经济与金融" to listOf("经济", "金融", "贸易", "关税", "通胀", "利率", "股市", "就业", "economy", "trade", "tariff", "inflation"),
            "科技与产业" to listOf("人工智能", "芯片", "半导体", "科技", "网络安全", "机器人", "ai", "semiconductor", "technology"),
            "社会与民生" to listOf("民众", "社会", "抗议", "示威", "移民", "难民", "住房", "罢工", "protest", "immigration", "refugees"),
            "环境与气候" to listOf("气候", "污染", "环境", "碳排放", "极端天气", "climate", "pollution"),
            "健康与医学" to listOf("疫情", "病毒", "疫苗", "医疗", "医院", "疾病", "pandemic", "virus", "vaccine"),
            "教育、文化与体育" to listOf("教育", "学校", "大学", "电影", "音乐", "文化", "奥运", "足球", "education", "culture", "olympics"),
            "历史争议事件" to listOf("六四", "天安门镇压", "八九民运", "历史争议", "政治清洗"),
            "历史" to listOf("历史", "史料", "历史档案", "二战", "冷战史", "历史研究")
        )
        val ranked = rules.mapNotNull { (category, words) ->
            val score = words.count { text.contains(it) }
            if (score > 0) category to score else null
        }.sortedByDescending { it.second }.map { it.first }
        val topic = extractTopicCategory(title)
        return (listOfNotNull(topic) + ranked).distinct().take(6)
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
     * Assign exactly one primary category using weighted headline/summary matches.
     * Headline matches carry more weight than summary matches.
     */
    private fun classifyArticle(title: String, summary: String): String {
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
        var bestCategory: String? = null
        var bestScore = 0
        rules.forEach { (category, keywords) ->
            var score = 0
            keywords.forEach { keyword ->
                if (headline.contains(keyword)) score += 3
                if (body.contains(keyword)) score += 1
            }
            if (score > bestScore) {
                bestScore = score
                bestCategory = category
            }
        }
        // Only use a fixed category when the article has a meaningful match.
        // Otherwise derive and persist a topic-specific category from its own content.
        return if (bestScore >= 2 && bestCategory != null) {
            bestCategory!!
        } else {
            extractTopicCategory(title) ?: deriveDynamicCategory(title, summary)
        }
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
