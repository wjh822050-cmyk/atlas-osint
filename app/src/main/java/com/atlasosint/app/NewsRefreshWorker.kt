package com.atlasosint.app

import android.content.Context
import android.net.Uri
import android.text.Html
import android.util.Xml
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.IOException
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

/**
 * Background RSS refresh. WorkManager runs this only when a network is available.
 * The same local rule classifier is used as the foreground app.
 */
class NewsRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val articles = fetchFeed()
            val db = NewsArchiveDbHelper(applicationContext)
            val knownLinks = db.getKnownArticleLinks(articles.map { it.link })
            val knownCategories = db.getCategoryCounts().keys
            val newArticles = articles.filterNot { it.link in knownLinks }
            val classified = newArticles.map { article ->
                ArchivedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    categories = NewsClassifier.classifyArticle(
                        article.title, article.summary, knownCategories
                    ),
                    classificationVersion = CLASSIFICATION_VERSION,
                    content = article.content
                )
            }
            if (classified.isNotEmpty()) db.saveArticles(classified)

            // Keep existing saved reports on the current deterministic rules as well.
            while (true) {
                val batch = db.getArticlesForReclassification(50, CLASSIFICATION_VERSION)
                if (batch.isEmpty()) break
                val categories = db.getCategoryCounts().keys
                db.saveArticles(batch.map { article ->
                    article.copy(
                        categories = NewsClassifier.classifyArticle(
                            article.title, article.summary, categories
                        ),
                        classificationVersion = CLASSIFICATION_VERSION
                    )
                })
            }
            Result.success()
        } catch (error: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private fun fetchFeed(): List<FeedArticle> {
        val connection = (URL(VOA_RSS_URL).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.11.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("VOA RSS HTTP $code")
            return connection.inputStream.use { parseFeed(it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFeed(input: java.io.InputStream): List<FeedArticle> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, null)
        }
        val articles = mutableListOf<FeedArticle>()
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
                        title = ""; link = ""; publishedAt = ""; summary = ""; content = ""
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> link = parser.getAttributeValue(null, "href")
                                ?: parser.nextText().trim()
                            "pubdate", "published", "updated" -> publishedAt = parser.nextText().trim()
                            "description", "summary", "content", "encoded" -> {
                                val raw = parser.nextText().trim()
                                if (raw.isNotBlank()) {
                                    val body = cleanBody(raw)
                                    if (body.length > content.length) content = body
                                    if (body.length > summary.length) summary = body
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
                        if (title.isNotBlank() && uri.scheme == "https" &&
                            (host == "voachinese.com" || host.endsWith(".voachinese.com"))) {
                            articles += FeedArticle(
                                title, link, publishedAt,
                                summary.take(MAX_SUMMARY_LENGTH),
                                content.take(MAX_CONTENT_LENGTH)
                            )
                        }
                        insideEntry = false
                        if (articles.size >= 30) break
                    }
                }
            }
        }
        if (articles.isEmpty()) throw IOException("RSS 中没有解析到有效的 VOA 新闻条目")
        return articles
    }

    private fun cleanBody(raw: String): String =
        Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace(Regex("\\s+"), " ").trim().take(MAX_CONTENT_LENGTH)

    private data class FeedArticle(
        val title: String,
        val link: String,
        val publishedAt: String,
        val summary: String,
        val content: String
    )

    companion object {
        private const val VOA_RSS_URL = "https://www.voachinese.com/api/zm_yql-vomx-tpeybti"
        private const val CLASSIFICATION_VERSION = 2
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_CONTENT_LENGTH = 100_000
        private const val MAX_RETRIES = 5
    }
}

/** Shared deterministic rules, extracted from the foreground classifier. */
internal object NewsClassifier {
    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史", "历史争议事件",
        "环境与气候", "健康与医学", "教育、文化与体育"
    )

    fun extractTopicCategory(title: String): String? {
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

    fun fetchVoAArticles(): List<VoAArticle> {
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

    fun parseFeed(input: java.io.InputStream): List<VoAArticle> {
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

    fun cleanFeedText(raw: String): String = cleanArticleBody(raw).take(MAX_SUMMARY_LENGTH)

    fun cleanArticleBody(raw: String): String {
        val plainText = Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
        return plainText.replace(Regex("\\s+"), " ").trim().take(MAX_ARTICLE_CONTENT_LENGTH)
    }

    fun classifyArticle(
        title: String,
        summary: String,
        knownCategories: Collection<String>
    ): List<String> = fallbackClassifyArticle(title, summary, knownCategories)

    /**
     * Deterministic local multi-label rules. No model, network download, or inference is used.
     */
    fun fallbackClassifyArticle(title: String, summary: String, knownCategories: Collection<String>): List<String> {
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
        // Previously created topic categories are durable rules: reuse them whenever
        // their exact topic phrase appears again in the headline or summary.
        val topicHeadline = title.lowercase(Locale.ROOT)
        val topicBody = summary.lowercase(Locale.ROOT)
        val knownTopicMatches = knownCategories
            .filterNot { it in categoryOrder }
            .filter { category ->
                val phrase = category.lowercase(Locale.ROOT)
                phrase.length >= 3 && (topicHeadline.contains(phrase) || topicBody.contains(phrase))
            }

        // Every article receives one or more categories. If no fixed or saved topic
        // rule applies, create a stable topic category from the article text.
        return (matchedCategories + knownTopicMatches).distinct().ifEmpty {
            listOf(extractTopicCategory(title) ?: deriveDynamicCategory(title, summary))
        }
    }

    fun deriveDynamicCategory(title: String, summary: String): String {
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

}
