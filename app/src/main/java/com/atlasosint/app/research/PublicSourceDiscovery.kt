package com.atlasosint.app.research

import android.util.Xml
import com.atlasosint.app.data.CollectedResearchItem
import com.atlasosint.app.data.ResearchQuestion
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Goal/question-driven RSS and Atom discovery. Results are leads, not verified facts. */
internal object PublicSourceDiscovery {
    private const val MAX_RESULTS_PER_QUERY = 12
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 10000

    internal fun feedUrls(query: String): List<Pair<String, String>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return listOf(
            "Google News（简体中文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=zh-CN&gl=CN&ceid=CN:zh-Hans",
            "Google News（繁体中文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=zh-TW&gl=TW&ceid=TW:zh-Hant",
            "Google News（美国英语）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=en-US&gl=US&ceid=US:en",
            "Google News（英国英语）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=en-GB&gl=GB&ceid=GB:en"
        )
    }

    /** Direct publisher feeds add independent reporting beyond search aggregators. */
    private fun publisherFeeds(): List<Pair<String, String>> = listOf(
        "BBC 中文" to "https://feeds.bbci.co.uk/zhongwen/simp/rss.xml",
        "BBC World" to "https://feeds.bbci.co.uk/news/world/rss.xml",
        "DW 中文" to "https://rss.dw.com/rdf/rss-chi-all",
        "DW English" to "https://rss.dw.com/rdf/rss-en-top",
        "CNA 新加坡亚洲新闻台" to "https://www.channelnewsasia.com/api/v1/rss-outbound-feed?_format=xml",
        "美国之音中文" to "https://www.voachinese.com/api/epiqq",
        "法国国际广播电台中文" to "https://www.rfi.fr/cn/rss",
        "美联社 AP" to "https://flipboard.com/@associatedpress/top-stories-u7govdf1z.rss",
        "自由亚洲电台中文" to "https://www.rfa.org/mandarin/rss2.xml",
        "NHK World" to "https://www.nhk.or.jp/rss/news/cat0.xml",
        "France 24" to "https://www.france24.com/en/rss",
        "Al Jazeera" to "https://www.aljazeera.com/xml/rss/all.xml",
        "The Guardian World" to "https://www.theguardian.com/world/rss",
        "纽约时报 World" to "https://rss.nytimes.com/services/xml/rss/nyt/World.xml",
        "NPR World" to "https://feeds.npr.org/1004/rss.xml",
        "中国新闻网" to "https://www.chinanews.com.cn/rss/scroll-news.xml",
        "联合早报" to "https://www.zaobao.com.sg/rss.xml",
        "South China Morning Post" to "https://www.scmp.com/rss/91/feed",
        "The Diplomat" to "https://thediplomat.com/feed/"
    )

    /** Broad, current-news goals need concise topical searches, not generated long-form questions. */
    internal fun discoveryQueries(objective: String, questions: List<ResearchQuestion>): List<String> {
        val target = objective.trim()
        val isCurrentNews = (target.contains("新闻") || target.contains("时事") ||
            target.contains("news", ignoreCase = true)) &&
            (target.contains("今天") || target.contains("今日") || target.contains("截至") ||
                target.contains("最新") || target.contains("近期") || target.contains("当前") ||
                target.contains("today", ignoreCase = true) || target.contains("latest", ignoreCase = true))

        if (isCurrentNews && target.contains("中国")) {
            return listOf(
                "中国 新闻 when:1d",
                "中国 国内 国际 新闻 when:1d",
                "中国 政治 经济 社会 科技 新闻 when:1d",
                "China news today"
            )
        }

        val questionQueries = questions.map { it.text.trim() }.filter { it.isNotBlank() }.distinct()
        return (listOf(target) + questionQueries).filter { it.isNotBlank() }.distinct().take(6)
    }

    fun discover(objective: String, questions: List<ResearchQuestion>): List<CollectedResearchItem> {
        val queries = discoveryQueries(objective, questions)
        require(queries.isNotEmpty()) { "调查目标和研究问题均为空，无法发现公开资料" }

        val results = linkedMapOf<String, CollectedResearchItem>()
        val failures = mutableListOf<String>()
        var successfulResponses = 0
        var successfulFeeds = 0
        var parsedEntries = 0

        queries.forEach { query ->
            feedUrls(query).forEach { (sourceName, feedUrl) ->
                try {
                    val items = fetchFeed(feedUrl, query, sourceName)
                    successfulResponses++
                    if (items.isEmpty()) {
                        failures += sourceName + "：RSS/XML 有效响应，但没有候选条目"
                    } else {
                        successfulFeeds++
                        parsedEntries += items.size
                        items.forEach { results.putIfAbsent(it.url, it) }
                    }
                } catch (error: Exception) {
                    failures += sourceName + "：" + (error.message ?: error.javaClass.simpleName)
                }
            }
        }

        // Fetch publisher feeds once per task, then retain only stories matching
        // the objective or one of its decomposed research questions.
        val targetTerms = (listOf(objective) + questions.map { it.text })
            .flatMap(::researchTerms)
            .distinct()
        publisherFeeds().forEach { (sourceName, feedUrl) ->
            try {
                val sourceItems = fetchFeed(feedUrl, objective, sourceName)
                successfulResponses++
                val items = sourceItems.filter { matchesResearchTarget(it, targetTerms, objective) }
                if (items.isEmpty()) {
                    failures += sourceName + "：已读取 " + sourceItems.size + " 条，但没有匹配研究目标"
                } else {
                    successfulFeeds++
                    parsedEntries += items.size
                    items.forEach { results.putIfAbsent(it.url, it) }
                }
            } catch (error: Exception) {
                failures += sourceName + "：" + (error.message ?: error.javaClass.simpleName)
            }
        }

        if (successfulResponses == 0) {
            throw IllegalStateException(
                "所有公开信息入口均未能读取有效 RSS/XML：" + failures.distinct().take(3).joinToString("；")
            )
        }
        if (results.isEmpty()) {
            throw IllegalStateException(
                "已成功读取 $successfulResponses 个 RSS/XML 响应，但没有发现与研究目标匹配的候选资料。" +
                    "这不是“没有相关资料”的可靠结论；可能是关键词匹配过严、来源内容格式变化或网络拦截。\n" +
                    "有效响应数：$successfulResponses；有匹配条目的来源数：$successfulFeeds。" +
                    if (failures.isNotEmpty()) "失败详情：" + failures.distinct().take(2).joinToString("；") else ""
            )
        }
        return results.values.toList()
    }

    private fun researchTerms(value: String): List<String> {
        val normalized = value.lowercase(Locale.ROOT)
        val latin = Regex("[a-z0-9]{3,}").findAll(normalized).map { it.value }.toList()
        val ignoredCjk = setOf("截至", "今天", "今日", "新闻", "时事", "最新", "近期", "当前",
            "相关", "调查", "研究", "问题", "资料", "信息", "情况", "发展", "动态", "影响",
            "方面", "哪些", "如何", "什么", "以及", "关于", "分析", "报告", "公开")
        val cjk = Regex("[\\u4e00-\\u9fff]{2,}").findAll(normalized)
            .flatMap { match ->
                val phrase = match.value
                (listOf(phrase) + phrase.windowed(2, 1)).asSequence()
            }
            .filter { it.length >= 2 && it !in ignoredCjk }
            .toList()
        return (latin + cjk).distinct()
    }

    private fun matchesResearchTarget(
        item: CollectedResearchItem,
        terms: List<String>,
        objective: String
    ): Boolean {
        val text = (item.title + " " + item.summary).lowercase(Locale.ROOT)
        if (terms.any { it.length >= 2 && text.contains(it) }) return true

        // Common bilingual equivalents keep Chinese objectives useful against
        // English-language international publishers without accepting all feed noise.
        val equivalents = mapOf(
            "中国" to listOf("china", "chinese", "beijing"),
            "美国" to listOf("united states", "u.s.", "american", "washington"),
            "俄罗斯" to listOf("russia", "russian", "moscow"),
            "乌克兰" to listOf("ukraine", "ukrainian", "kyiv"),
            "台湾" to listOf("taiwan", "taipei"),
            "日本" to listOf("japan", "japanese", "tokyo"),
            "伊朗" to listOf("iran", "iranian", "tehran"),
            "以色列" to listOf("israel", "israeli", "jerusalem"),
            "朝鲜" to listOf("north korea", "pyongyang"),
            "韩国" to listOf("south korea", "seoul")
        )
        return equivalents.any { (key, values) ->
            objective.contains(key) && values.any { text.contains(it) }
        }
    }

    private fun fetchFeed(feedUrl: String, query: String, sourceName: String): List<CollectedResearchItem> {
        val connection = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 ATLAS-OSINT/0.23")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
        }
        try {
            val status = connection.responseCode
            require(status in 200..299) { "$sourceName 返回 HTTP $status" }
            require(connection.contentType?.contains("html", ignoreCase = true) != true) {
                "$sourceName 返回了网页而不是 RSS/XML"
            }
            connection.inputStream.use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, null)
                val items = mutableListOf<CollectedResearchItem>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && items.size < MAX_RESULTS_PER_QUERY) {
                    if (event == XmlPullParser.START_TAG &&
                        (parser.name.equals("item", ignoreCase = true) ||
                            parser.name.equals("entry", ignoreCase = true))) {
                        parseEntry(parser, query, sourceName)?.let(items::add)
                    }
                    event = parser.next()
                }
                return items
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Resolve ordinary HTTP redirectors. Google News article IDs are opaque and
     * resolving them server-side is rate-limited (HTTP 429); return the original
     * Google URL so a full browser can execute Google's JavaScript redirect.
     */
    internal fun resolveArticleUrl(rawUrl: String): String {
        val uri = android.net.Uri.parse(rawUrl)
        require(uri.scheme == "https" || uri.scheme == "http") { "来源链接不是有效的 HTTP(S) 地址" }
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host == "news.google.com" &&
            (uri.path.orEmpty().contains("/rss/articles/") ||
                uri.path.orEmpty().contains("/read/") ||
                uri.path.orEmpty().contains("/articles/"))) {
            return rawUrl
        }

        val connection = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 ATLAS-OSINT/0.23")
        }
        try {
            val status = connection.responseCode
            require(status in 200..299) { "来源跳转失败：HTTP $status" }
            val finalUrl = connection.url.toString()
            val finalUri = android.net.Uri.parse(finalUrl)
            require((finalUri.scheme == "https" || finalUri.scheme == "http") &&
                !finalUri.host.isNullOrBlank()) { "来源跳转后得到无效网址" }
            return finalUrl
        } finally {
            connection.disconnect()
        }
    }

    /** Supports RSS item/link text and Atom entry/link href attributes. */
    private fun parseEntry(
        parser: XmlPullParser,
        query: String,
        fallbackSource: String
    ): CollectedResearchItem? {
        val entryTag = parser.name
        val entryDepth = parser.depth
        var title = ""
        var link = ""
        var source = fallbackSource
        var published = ""
        var description = ""

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == entryDepth &&
                    parser.name.equals(entryTag, ignoreCase = true)) &&
            event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                when (tag) {
                    "link" -> {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank()) {
                            link = href
                            event = parser.next()
                        } else {
                            link = readElementText(parser)
                            event = parser.eventType
                        }
                    }
                    "title" -> {
                        title = readElementText(parser)
                        event = parser.eventType
                    }
                    "source", "creator" -> {
                        val value = readElementText(parser)
                        if (value.isNotBlank()) source = value
                        event = parser.eventType
                    }
                    "pubdate", "published", "updated" -> {
                        published = readElementText(parser)
                        event = parser.eventType
                    }
                    "description", "summary", "encoded", "content" -> {
                        val value = readElementText(parser)
                        if (value.isNotBlank()) description = value
                        event = parser.eventType
                    }
                    else -> event = parser.next()
                }
            } else {
                event = parser.next()
            }
        }

        val cleanUrl = link.trim()
        if (title.isBlank() || !(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) return null
        val cleanSummary = description.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
        return CollectedResearchItem(
            id = 0, taskId = 0, researchQuestion = query, title = title.trim(),
            url = cleanUrl, source = source, publishedAt = published,
            summary = cleanSummary.take(1200), collectedAt = System.currentTimeMillis()
        )
    }

    private fun readElementText(parser: XmlPullParser): String {
        val depth = parser.depth
        val value = StringBuilder()
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth) &&
            event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) value.append(parser.text)
            event = parser.next()
        }
        return value.toString().trim()
    }
}
