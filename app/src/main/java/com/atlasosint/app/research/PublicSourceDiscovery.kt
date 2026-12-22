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
            "Google News（中文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=zh-CN&gl=CN&ceid=CN:zh-Hans",
            "Google News（英文）" to "https://news.google.com/rss/search?q=" + encoded + "&hl=en-US&gl=US&ceid=US:en",
            "Bing News RSS" to "https://www.bing.com/news/search?q=" + encoded + "&format=rss"
        )
    }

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
        var successfulFeeds = 0
        var parsedEntries = 0

        queries.forEach { query ->
            feedUrls(query).forEach { (sourceName, feedUrl) ->
                try {
                    val items = fetchFeed(feedUrl, query, sourceName)
                    successfulFeeds++
                    parsedEntries += items.size
                    items.forEach { results.putIfAbsent(it.url, it) }
                } catch (error: Exception) {
                    failures += sourceName + "：" + (error.message ?: error.javaClass.simpleName)
                }
            }
        }

        if (successfulFeeds == 0) {
            throw IllegalStateException(
                "所有公开搜索入口均连接失败：" + failures.distinct().take(3).joinToString("；")
            )
        }
        if (results.isEmpty()) {
            throw IllegalStateException(
                "搜索请求有 $successfulFeeds 个成功响应，但 RSS/Atom 未解析出任何候选新闻条目。" +
                    "这不是“没有相关新闻”的可靠结论；可能是搜索服务返回格式变化、反爬页面或网络拦截。" +
                    if (failures.isNotEmpty()) "失败详情：" + failures.distinct().take(2).joinToString("；") else ""
            )
        }
        return results.values.toList()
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
     * Resolve aggregator links to publisher URLs before opening them.
     * Google News RSS item links are opaque redirect tokens; ordinary HTTP redirect
     * following stops on a Google interstitial, so use its current garturl RPC.
     */
    internal fun resolveArticleUrl(rawUrl: String): String {
        val uri = android.net.Uri.parse(rawUrl)
        require(uri.scheme == "https" || uri.scheme == "http") { "来源链接不是有效的 HTTP(S) 地址" }
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host == "news.google.com" &&
            (uri.path.orEmpty().contains("/rss/articles/") || uri.path.orEmpty().contains("/read/"))) {
            return resolveGoogleNewsUrl(rawUrl)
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

    private fun resolveGoogleNewsUrl(rawUrl: String): String {
        val uri = android.net.Uri.parse(rawUrl)
        val articleId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Google News 文章编号缺失")
        val pageConnection = (URL("https://news.google.com/rss/articles/" + articleId).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI")
        }
        val html = try {
            require(pageConnection.responseCode in 200..299) { "Google News 解析页面请求失败：HTTP ${pageConnection.responseCode}" }
            pageConnection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            pageConnection.disconnect()
        }
        val signature = Regex("""data-n-a-sg="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: throw IllegalStateException("Google News 未提供链接签名，无法解析原文地址")
        val timestamp = Regex("""data-n-a-ts="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: throw IllegalStateException("Google News 未提供链接时间戳，无法解析原文地址")

        val inner = """["garturlreq",[["X","X",["X","X"],null,null,1,1,"US:en",null,1,null,null,null,null,null,0,1],"X","X",1,[1,1,1],1,1,null,0,0,null,0],"$articleId",$timestamp,"$signature"]"""
        val request = org.json.JSONArray().put(
            org.json.JSONArray().put(
                org.json.JSONArray().put("Fbv4je").put(inner).put(org.json.JSONObject.NULL).put("generic")
            )
        ).toString()
        val postBody = "f.req=" + URLEncoder.encode(request, "UTF-8")
        val rpc = (URL("https://news.google.com/_/DotsSplashUi/data/batchexecute?rpcids=Fbv4je").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
        }
        val response = try {
            rpc.outputStream.use { it.write(postBody.toByteArray(Charsets.UTF_8)) }
            require(rpc.responseCode in 200..299) { "Google News 原文解析失败：HTTP ${rpc.responseCode}" }
            rpc.inputStream.bufferedReader().use { it.readText() }
        } finally {
            rpc.disconnect()
        }
        val payload = response.substringAfter("\\n\\n", response).trim()
        val row = org.json.JSONArray(payload).getJSONArray(0)
        val encodedResult = row.optString(2).takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalStateException("Google News 未返回原文地址（可能触发限流）")
        val resolved = org.json.JSONArray(encodedResult).optString(1)
        val resolvedUri = android.net.Uri.parse(resolved)
        require((resolvedUri.scheme == "https" || resolvedUri.scheme == "http") &&
            !resolvedUri.host.isNullOrBlank() && resolvedUri.host != "news.google.com") {
            "Google News 返回的原文地址无效"
        }
        return resolved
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
