package com.atlasosint.app.research

import android.util.Xml
import com.atlasosint.app.data.CollectedResearchItem
import com.atlasosint.app.data.ResearchQuestion
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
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

    /** Build compact topic searches; generated full-sentence questions are not search queries. */
    internal fun discoveryQueries(objective: String, questions: List<ResearchQuestion>): List<String> {
        val target = objective.trim()
        if (target.isBlank()) return emptyList()

        val temporalScope = temporalScope(target, questions)
        val current = isCurrentRequest(temporalScope)
        val timeOperator = when {
            Regex("20\\d{2}-\\d{2}-\\d{2}|20\\d{2}年\\d{1,2}月\\d{1,2}日?").containsMatchIn(temporalScope) ->
                googleExplicitDateFilter(temporalScope)
            temporalScope.contains("今天") || temporalScope.contains("今日") ||
                temporalScope.contains("today", ignoreCase = true) -> googleTodayFilter()
            temporalScope.contains("过去24小时") || temporalScope.contains("最近24小时") -> "when:1d"
            temporalScope.contains("最近7天") || temporalScope.contains("过去7天") || temporalScope.contains("最近一周") -> "when:7d"
            temporalScope.contains("最近30天") || temporalScope.contains("过去30天") || temporalScope.contains("最近一个月") -> "when:30d"
            current -> "when:1d"
            else -> ""
        }
        val topic = extractTopic(target)
        val dimensionTerms = mapOf(
            "决策主体与过程" to "机构 决策 官员",
            "政策目标与动因" to "政策目标 动因 原因",
            "执行与落实" to "政策执行 实施 进度",
            "各方立场" to "各方立场 官方回应 声明",
            "行动与部署变化" to "军事行动 兵力部署 袭击",
            "参与方与能力" to "参与方 部队 装备",
            "战略目的与约束" to "战略目标 后勤 约束",
            "升级与外溢风险" to "冲突升级 外溢 风险",
            "规模与趋势" to "规模 趋势 数据",
            "传导机制" to "供应链 金融 传导",
            "受影响主体" to "受影响国家 行业 企业",
            "政策与市场反应" to "政府 企业 市场回应",
            "技术与产品事实" to "技术 产品 性能",
            "研发与控制主体" to "研发 制造 企业",
            "产业链影响" to "产业链 供应链 影响",
            "竞争与限制" to "竞争 技术限制 替代",
            "法律依据与管辖" to "法律依据 司法管辖",
            "程序与关键节点" to "程序进展 关键节点",
            "当事方主张与证据" to "当事方 主张 证据",
            "可能后果" to "法律后果 后续程序",
            "时间线与最新状态" to "事件进展 最新状态",
            "来源与证据核验" to "原始文件 独立来源 证据",
            "影响与后续观察" to "实际影响 后续变化"
        )
        val dimensions = questions.mapNotNull { question ->
            val label = question.text.substringBefore("：").substringBefore(":").trim()
            dimensionTerms[label]
        }.distinct().take(5)

        val queries = mutableListOf<String>()
        queries += listOf(topic, timeOperator).filter { it.isNotBlank() }.joinToString(" ")
        dimensions.forEach { dimension ->
            queries += listOf(topic, dimension, timeOperator).filter { it.isNotBlank() }.joinToString(" ")
        }
        if (current && topic.contains("中国")) {
            queries += listOf("中国 国内新闻", "中国 国际新闻", "中国 政治经济社会").map {
                listOf(it, timeOperator).filter(String::isNotBlank).joinToString(" ")
            }
        }
        return queries.filter { it.isNotBlank() }.distinct().take(6)
    }

    private fun googleTodayFilter(now: Long = System.currentTimeMillis()): String {
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val start = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        calendar.add(java.util.Calendar.DAY_OF_MONTH, 1)
        val end = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        return "after:$start before:$end"
    }

    private fun googleExplicitDateFilter(value: String): String {
        val match = Regex("(20\\d{2})-(\\d{2})-(\\d{2})|20\\d{2}年\\d{1,2}月\\d{1,2}日?").find(value)
            ?: return ""
        val parts = if (match.value.contains("-")) match.value.split("-")
            else Regex("\\d+").findAll(match.value).map { it.value }.toList()
        if (parts.size < 3) return ""
        val calendar = java.util.Calendar.getInstance().apply {
            set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val start = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        calendar.add(java.util.Calendar.DAY_OF_MONTH, 1)
        val end = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        return "after:$start before:$end"
    }

    private fun temporalScope(objective: String, questions: List<ResearchQuestion>): String {
        val explicitTime = Regex(
            "(今天|今日|截至|过去24小时|最近24小时|最近[0-9一二三四五六七八九十]+天|" +
                "过去[0-9一二三四五六七八九十]+天|最近一周|过去一周|最近一个月|" +
                "20\\d{2}-\\d{2}-\\d{2}|20\\d{2}年\\d{1,2}月\\d{1,2}日?)|" +
                "(?i)today|last 24 hours|past 7 days"
        )
        val questionScopes = questions.map { it.text }.filter { explicitTime.containsMatchIn(it) }
        return (listOf(objective) + questionScopes).joinToString(" ")
    }

    private fun isCurrentRequest(value: String): Boolean =
        listOf("今天", "今日", "截至", "最新", "当前", "过去24小时", "最近24小时",
            "最近7天", "过去7天", "最近一周", "最近30天", "过去30天", "最近一个月",
            "today", "latest", "last 24 hours", "past 7 days")
            .any { value.contains(it, ignoreCase = true) }

    private fun extractTopic(value: String): String {
        var topic = value.trim()
        topic = topic.replace(Regex("(?i)\\b(as of today|today|latest|news|current)\\b"), " ")
        topic = topic.replace(Regex("(截至)?(今天|今日|目前|当前|最新|近期|过去24小时|最近24小时|最近7天|过去7天|最近一周|最近30天|过去30天|最近一个月)"), " ")
        topic = topic.replace(Regex("20\\d{2}-\\d{2}-\\d{2}|20\\d{2}年\\d{1,2}月\\d{1,2}日?"), " ")
        topic = topic.replace(Regex("(的)?(新闻|时事|动态|情况|资料|信息)$"), " ")
        topic = topic.replace(Regex("\\s+"), " ").trim(' ', '，', ',', '。', '？', '?')
        return topic.ifBlank { value.trim() }
    }

    fun discover(objective: String, questions: List<ResearchQuestion>): List<CollectedResearchItem> {
        val queries = discoveryQueries(objective, questions)
        require(queries.isNotEmpty()) { "调查目标和研究问题均为空，无法发现公开资料" }

        val results = linkedMapOf<String, CollectedResearchItem>()
        val failures = mutableListOf<String>()
        var successfulResponses = 0
        var successfulFeeds = 0
        var parsedEntries = 0
        val temporalRequest = temporalScope(objective, questions)
        val window = timeWindow(temporalRequest)

        queries.forEach { query ->
            feedUrls(query).forEach { (sourceName, feedUrl) ->
                try {
                    val items = fetchFeed(feedUrl, query, sourceName)
                    successfulResponses++
                    val filtered = items.filter { matchesResearchTarget(it, objective, window) }
                    if (filtered.isEmpty()) {
                        failures += sourceName + "：RSS/XML 有效响应，但没有符合时间范围的候选条目"
                    } else {
                        successfulFeeds++
                        parsedEntries += filtered.size
                        filtered.forEach { results.putIfAbsent(it.url, it) }
                    }
                } catch (error: Exception) {
                    failures += sourceName + "：" + (error.message ?: error.javaClass.simpleName)
                }
            }
        }

        publisherFeeds().forEach { (sourceName, feedUrl) ->
            try {
                val sourceItems = fetchFeed(feedUrl, objective, sourceName)
                successfulResponses++
                val items = sourceItems.filter { matchesResearchTarget(it, objective, window) }
                if (items.isEmpty()) {
                    failures += sourceName + "：读取 " + sourceItems.size +
                        " 条，严格主题/时间筛选后为 0 条"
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

    private data class TimeWindow(val startInclusive: Long, val endInclusive: Long)

    private fun timeWindow(objective: String, now: Long = System.currentTimeMillis()): TimeWindow? {
        val text = objective.lowercase(Locale.ROOT)
        val day = 24L * 60 * 60 * 1000

        val isoDate = Regex("(20\\d{2})-(\\d{2})-(\\d{2})").find(text)
        val chineseDate = Regex("(20\\d{2})年(\\d{1,2})月(\\d{1,2})日?").find(text)
        val dateParts = isoDate?.groupValues?.drop(1) ?: chineseDate?.groupValues?.drop(1)
        if (dateParts != null) {
            val year = dateParts[0].toInt()
            val month = dateParts[1].toInt()
            val date = dateParts[2].toInt()
            val calendar = java.util.Calendar.getInstance().apply {
                set(year, month - 1, date, 0, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val start = calendar.timeInMillis
            calendar.add(java.util.Calendar.DAY_OF_MONTH, 1)
            return TimeWindow(start, calendar.timeInMillis - 1)
        }

        val duration = when {
            text.contains("最近7天") || text.contains("过去7天") ||
                text.contains("最近一周") || text.contains("past 7 days") -> 7 * day
            text.contains("最近30天") || text.contains("过去30天") ||
                text.contains("最近一个月") -> 30 * day
            text.contains("过去24小时") || text.contains("最近24小时") ||
                text.contains("last 24 hours") -> day
            text.contains("today") || text.contains("今天") || text.contains("今日") ||
                text.contains("截至") || text.contains("最新") || text.contains("当前") -> {
                val calendar = java.util.Calendar.getInstance().apply { timeInMillis = now }
                calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
                calendar.set(java.util.Calendar.MINUTE, 0)
                calendar.set(java.util.Calendar.SECOND, 0)
                calendar.set(java.util.Calendar.MILLISECOND, 0)
                return TimeWindow(calendar.timeInMillis, now)
            }
            else -> return null
        }
        return TimeWindow(now - duration, now)
    }

    private fun parsePublishedAt(value: String): Long? {
        val text = value.trim()
        if (text.isBlank()) return null
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, dd MMM yyyy HH:mm z",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                if (pattern.endsWith("'Z'")) format.timeZone = java.util.TimeZone.getTimeZone("UTC")
                return format.parse(text)?.time
            } catch (_: Exception) {
                // Try the next known RSS/Atom date representation.
            }
        }
        return null
    }

    private fun isWithinRequestedTime(item: CollectedResearchItem, window: TimeWindow?): Boolean {
        if (window == null) return true
        val published = parsePublishedAt(item.publishedAt) ?: return false
        return published in window.startInclusive..window.endInclusive
    }

    private val ignoredTerms = setOf(
        "截至", "今天", "今日", "新闻", "时事", "最新", "近期", "当前", "相关", "调查",
        "研究", "问题", "资料", "信息", "情况", "发展", "动态", "影响", "方面", "哪些",
        "如何", "什么", "以及", "关于", "分析", "报告", "公开", "时间线", "最新状态",
        "来源", "证据", "核验", "后续", "观察", "事件", "目前", "一个", "这个", "那个"
    )

    private fun cjkBigrams(value: String): Set<String> =
        Regex("[\\u4e00-\\u9fff]{2,}").findAll(value.lowercase(Locale.ROOT))
            .flatMap { it.value.windowed(2, 1).asSequence() }
            .filter { it !in ignoredTerms }
            .toSet()

    private fun latinTerms(value: String): Set<String> =
        Regex("[a-z0-9]{3,}").findAll(value.lowercase(Locale.ROOT))
            .map { it.value }
            .filter { it !in setOf("the", "and", "for", "with", "from", "about", "which", "what",
                "when", "where", "have", "been", "that", "this", "into", "their", "they",
                "official", "statements", "describe", "independent", "reports", "document",
                "impact", "timeline", "latest", "status", "sources", "evidence", "verify") }
            .toSet()

    private fun matchesResearchTarget(
        item: CollectedResearchItem,
        objective: String,
        window: TimeWindow?
    ): Boolean {
        if (!isWithinRequestedTime(item, window)) return false
        val title = item.title.lowercase(Locale.ROOT)
        val text = (item.title + " " + item.summary).lowercase(Locale.ROOT)
        val topic = extractTopic(objective).lowercase(Locale.ROOT)
        if (topic.isBlank()) return false

        val topicCjk = cjkBigrams(topic)
        val articleCjk = cjkBigrams(text)
        val topicLatin = latinTerms(topic)
        val articleLatin = latinTerms(text)

        // A deliberately broad "China news today" request is entity-scoped,
        // while specific investigations must match multiple topic signals.
        val broadChinaNews = topic.replace(" ", "").let {
            it == "中国" || it == "中国新闻" || it == "中国国内国际"
        } && isCurrentRequest(objective)
        if (broadChinaNews) {
            return listOf("中国", "china", "chinese", "beijing").any { text.contains(it) }
        }

        if (topic.length >= 5 && text.contains(topic)) return true
        val matchedCjk = topicCjk.intersect(articleCjk).size
        val requiredCjk = when {
            topicCjk.size <= 2 -> topicCjk.size
            topicCjk.size <= 5 -> 2
            else -> 3
        }
        val cjkMatch = topicCjk.isNotEmpty() && matchedCjk >= requiredCjk &&
            matchedCjk.toDouble() / topicCjk.size >= 0.22

        val matchedLatin = topicLatin.intersect(articleLatin).size
        val latinMatch = topicLatin.isNotEmpty() &&
            matchedLatin >= if (topicLatin.size <= 2) topicLatin.size else 2

        // Cross-language entity aliases are only one anchor; a second topical
        // signal is still required to prevent "same country" false positives.
        val aliases = mapOf(
            "中国" to listOf("china", "chinese", "beijing"),
            "美国" to listOf("united states", "american", "washington"),
            "俄罗斯" to listOf("russia", "russian", "moscow"),
            "乌克兰" to listOf("ukraine", "ukrainian", "kyiv"),
            "台湾" to listOf("taiwan", "taipei"),
            "日本" to listOf("japan", "japanese", "tokyo"),
            "伊朗" to listOf("iran", "iranian", "tehran"),
            "以色列" to listOf("israel", "israeli", "jerusalem"),
            "朝鲜" to listOf("north korea", "pyongyang"),
            "韩国" to listOf("south korea", "seoul")
        )
        val alias = aliases.entries.firstOrNull { topic.contains(it.key) }
        val aliasMatch = alias != null && alias.value.any { text.contains(it) } &&
            (topicCjk.size > 2 || topicLatin.size > 1) &&
            (matchedCjk >= 2 || matchedLatin >= 2)
        return cjkMatch || latinMatch || aliasMatch
    }

    internal fun isRelevantCandidate(
        item: CollectedResearchItem,
        objective: String,
        now: Long = System.currentTimeMillis()
    ): Boolean = matchesResearchTarget(item, objective, timeWindow(objective, now))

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
                    "pubdate", "published", "updated", "date" -> {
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
