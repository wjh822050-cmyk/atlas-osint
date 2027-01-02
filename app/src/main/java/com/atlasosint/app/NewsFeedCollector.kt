package com.atlasosint.app

import android.net.Uri
import android.text.Html
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.CompletionService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.zip.GZIPInputStream

internal data class NewsFeedCollectionResult(
    val items: List<DataItem>,
    val successfulFeeds: Int,
    val failedFeeds: Int,
    val failureSamples: List<String>
)

private data class ParsedNews(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val source: String,
    val category: String
)

private data class FeedOutcome(
    val feed: NewsFeed,
    val items: List<ParsedNews>,
    val error: String? = null
)

internal object NewsFeedCollector {
    private const val GLOBAL_CONCURRENCY = 8
    private const val PER_HOST_CONCURRENCY = 3
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_ITEMS_PER_FEED = 80
    private const val MAX_SUMMARY_CHARS = 900
    private val STRUCTURED_CATEGORIES = setOf("港口船舶动态", "港口吞吐与海运趋势", "港口吞吐与贸易物流", "海底电缆与通信韧性", "能源供应与天然气依赖", "能源进口与燃料结构")

    private val hostLimits = ConcurrentHashMap<String, Semaphore>()

    fun collect(
        onProgress: (batch: List<DataItem>, completed: Int, total: Int, foundItems: Int, failedFeeds: Int) -> Unit = { _, _, _, _, _ -> }
    ): NewsFeedCollectionResult {
        val feeds = NewsFeedCatalog.feeds
        val executor = Executors.newFixedThreadPool(GLOBAL_CONCURRENCY)
        val completion: CompletionService<FeedOutcome> = ExecutorCompletionService(executor)
        val allItems = mutableListOf<ParsedNews>()
        val failures = mutableListOf<String>()
        var successful = 0
        var completed = 0

        try {
            feeds.forEach { feed ->
                completion.submit(Callable {
                    try {
                        FeedOutcome(feed, downloadAndParse(feed))
                    } catch (error: Exception) {
                        FeedOutcome(feed, emptyList(), error.message ?: error.javaClass.simpleName)
                    }
                })
            }

            repeat(feeds.size) {
                val outcome = completion.take().get()
                completed++
                var batch = emptyList<DataItem>()
                if (outcome.error == null) {
                    successful++
                    allItems.addAll(outcome.items)
                    batch = outcome.items.map { toDataItem(it) }
                } else {
                    failures.add(outcome.feed.name + "：" + outcome.error)
                }
                onProgress(batch, completed, feeds.size, allItems.size, failures.size)
            }
        } finally {
            executor.shutdownNow()
        }

        val merged = allItems
            .filter { it.title.isNotBlank() && it.link.startsWith("http") }
            .groupBy {
                if (it.category in STRUCTURED_CATEGORIES) {
                    it.link + "|" + it.title + "|" + it.publishedAt
                } else {
                    normalizeLink(it.link)
                }
            }
            .values
            .map { duplicates ->
                val first = duplicates.maxByOrNull { it.publishedAt } ?: duplicates.first()
                val sources = duplicates.map { it.source }.distinct().sorted()
                first.copy(source = sources.joinToString(" · "))
            }
            .sortedByDescending { it.publishedAt }
            .take(250)

        val data = merged.map { toDataItem(it) }

        return NewsFeedCollectionResult(
            items = data,
            successfulFeeds = successful,
            failedFeeds = failures.size,
            failureSamples = failures.take(6)
        )
    }

    private fun toDataItem(item: ParsedNews): DataItem {
        val canonical = normalizeLink(item.link)
        val summary = item.summary
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim() }
            .take(MAX_SUMMARY_CHARS)
        val stableId = if (item.category in STRUCTURED_CATEGORIES) {
            sha256(canonical + "|" + item.title + "|" + item.publishedAt)
        } else {
            sha256(canonical)
        }
        val quality = when (item.category) {
            "港口船舶动态" -> "台湾港务公司公开港口进出记录；不是完整AIS航迹，也不能单凭船型推断军事身份。"
            "海底电缆与通信韧性" -> "台湾数位发展部公开海缆故障清单；故障与预计修复状态以官方最新页面为准。"
            "能源供应与天然气依赖" -> "台湾能源署月度天然气供需统计；不是实时库存或剩余可用天数。"
            "能源进口与燃料结构" -> "台湾能源署月度能源供给统计；反映煤、油、天然气供给与进口构成，不是港口库存或实时可用天数。"
            "港口吞吐与海运趋势" -> "台湾港务公司月度港口船舶艘次与总吨位统计；属于汇总统计，不是实时船舶轨迹。"
            "港口吞吐与贸易物流" -> "台湾港务公司月度港口货运量统计；按海关申报汇总，存在发布时滞。"
            "解放军军机与舰艇活动" -> "台湾国防部每日公开动态公告；具体统计口径以原始公告为准。"
            else -> "公开来源条目；标题、摘要和发布时间来自发布源响应，判断时应回查原文。"
        }
        return DataItem(
            id = "news:" + stableId.take(32),
            title = cleanFeedText(item.title).take(240),
            domain = item.category,
            source = item.source,
            url = item.link,
            observedAt = item.publishedAt,
            detail = summary.ifBlank { "来源未提供摘要；请打开原文核验。" },
            quality = quality
        )
    }

    private fun downloadAndParse(feed: NewsFeed): List<ParsedNews> {
        when (feed.type) {
            NewsFeedType.TAIWAN_MND_PLA_HTML -> return downloadMndPlaActivity(feed)
            NewsFeedType.TAIWAN_PORT_XML -> return downloadPortXml(feed)
            NewsFeedType.TAIWAN_CABLE_HTML -> return downloadCableStatus(feed)
            NewsFeedType.TAIWAN_ENERGY_CSV -> return downloadEnergyCsv(feed)
            NewsFeedType.TAIWAN_ENERGY_SUPPLY_CSV -> return downloadEnergySupplyCsv(feed)
            NewsFeedType.TAIWAN_PORT_STATS_CSV, NewsFeedType.TAIWAN_CARGO_STATS_CSV -> return downloadTaiwanPortStatsCsv(feed)
            NewsFeedType.RSS_ATOM -> Unit
        }
        if (feed.url.contains("yth.ctdsb.net/amc/client/listContentByColumn")) {
            return downloadJimuNews(feed.name)
        }
        val host = URL(feed.url).host.lowercase(Locale.ROOT)
        val semaphore = hostLimits.getOrPut(host) { Semaphore(PER_HOST_CONCURRENCY) }
        semaphore.acquire()
        try {
            val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ATLAS-OSINT/0.54 Android RSS Collector")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                setRequestProperty("Accept-Encoding", "gzip")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val raw = connection.inputStream
                val stream: InputStream = if (connection.contentEncoding.equals("gzip", true)) GZIPInputStream(raw) else raw
                return stream.use { parseFeed(it, feed) }
            } finally {
                connection.disconnect()
            }
        } finally {
            semaphore.release()
        }
    }

    private fun parseFeed(input: InputStream, feed: NewsFeed): List<ParsedNews> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        val result = mutableListOf<ParsedNews>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && result.size < MAX_ITEMS_PER_FEED) {
            if (event == XmlPullParser.START_TAG &&
                (parser.name.equals("item", true) || parser.name.equals("entry", true))
            ) {
                val itemTag = parser.name
                var title = ""
                var link = ""
                var summary = ""
                var date = ""
                var itemEvent = parser.next()
                while (!(itemEvent == XmlPullParser.END_TAG && parser.name.equals(itemTag, true))) {
                    if (itemEvent == XmlPullParser.END_DOCUMENT) break
                    if (itemEvent == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                    ?: parser.getAttributeValue("http://www.w3.org/1999/xlink", "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank()) {
                                    if (rel.isNullOrBlank() || rel == "alternate") link = href.trim()
                                } else {
                                    val textValue = readElementText(parser).trim()
                                    if (textValue.isNotBlank()) link = textValue
                                }
                            }
                            "description", "summary", "content", "encoded" -> {
                                val value = readElementText(parser).trim()
                                if (summary.isBlank() || value.length > summary.length) summary = value
                            }
                            "pubdate", "published", "updated", "date", "issued" -> {
                                val value = parser.nextText().trim()
                                if (date.isBlank() || parser.name.equals("published", true)) date = value
                            }
                            "guid", "id" -> {
                                val value = parser.nextText().trim()
                                if (link.isBlank() && value.isNotBlank()) link = value
                            }
                        }
                    }
                    itemEvent = parser.next()
                }
                val resolvedLink = resolveLink(feed.url, link)
                if (title.isNotBlank() && resolvedLink.startsWith("http") && isRelevant(feed, title, summary)) {
                    result.add(
                        ParsedNews(
                            cleanFeedText(title),
                            resolvedLink,
                            summary,
                            parseDate(date),
                            feed.name,
                            feed.category
                        )
                    )
                }
            }
            event = parser.next()
        }
        if (result.isEmpty()) throw IllegalStateException("响应未解析出RSS/Atom新闻条目")
        return result
    }

    private fun readElementText(parser: XmlPullParser): String {
        val elementDepth = parser.depth
        val value = StringBuilder()
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == elementDepth)) {
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT || event == XmlPullParser.ENTITY_REF) {
                value.append(parser.text)
            }
            event = parser.next()
        }
        return value.toString()
    }

    private fun downloadMndPlaActivity(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾国防部动态列表 HTTP $code")
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val anchorPattern = Regex(
                """<a\b[^>]*href\s*=\s*["'][^"']*/news/plaact/(\d+)[^"']*["'][^>]*>(.*?)</a>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            val datePattern = Regex("""(\d{2,3}\.\d{1,2}\.\d{1,2})""")
            val results = mutableListOf<ParsedNews>()
            anchorPattern.findAll(html).forEach { match ->
                val articleId = match.groupValues[1]
                val title = cleanFeedText(match.groupValues[2])
                val prefix = html.substring(0, match.range.first.coerceAtMost(html.length))
                val rocDate = datePattern.findAll(prefix).lastOrNull()?.groupValues?.get(1)
                val publishedAt = rocDate?.let { parseRocDate(it) } ?: 0L
                if (articleId.isNotBlank() && title.isNotBlank()) {
                    val articleUrl = "https://www.mnd.gov.tw/news/news/plaact/" + articleId
                    results.add(
                        ParsedNews(
                            title,
                            articleUrl,
                            "台湾国防部每日公布的解放军台海周边海、空域动态；请打开官方公告核对机舰数量、活动区域和统计口径。",
                            publishedAt,
                            feed.name,
                            feed.category
                        )
                    )
                }
            }
            if (results.isEmpty()) throw IllegalStateException("台湾国防部页面未解析出每日动态链接")
            return results
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadPortXml(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.58 Android Open Data Collector")
            setRequestProperty("Accept", "application/xml, text/xml, */*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾港口数据 HTTP $code")
            val bytes = connection.inputStream.use { it.readBytes() }
            val prefix = String(bytes, 0, minOf(bytes.size, 160), Charsets.US_ASCII)
            val declaredBig5 = prefix.contains("BIG5", ignoreCase = true) || connection.contentType.orEmpty().contains("big5", ignoreCase = true)
            val body = String(bytes, if (declaredBig5) Charset.forName("Big5") else Charsets.UTF_8)
            return if (Regex("""<ship\b""", RegexOption.IGNORE_CASE).containsMatchIn(prefix)) {
                // Preserve original bytes so XmlPullParser can honor the XML encoding declaration (e.g. BIG5).
                parsePortXml(bytes.inputStream(), feed)
            } else {
                parsePortText(body, feed)
            }
        } finally {
            connection.disconnect()
        }
    }


    private fun parsePortText(body: String, feed: NewsFeed): List<ParsedNews> {
        val results = mutableListOf<ParsedNews>()
        val rowPattern = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellPattern = Regex("""<t[dh]\b[^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        rowPattern.findAll(body).forEach { row ->
            val cells = cellPattern.findAll(row.groupValues[1]).map { cleanFeedText(it.groupValues[1]) }.toList()
            if (cells.size >= 22) {
                results.add(portFieldsToNews(cells.take(22), feed))
            }
        }
        if (results.isEmpty()) {
            val plain = Html.fromHtml(body, Html.FROM_HTML_MODE_COMPACT).toString()
            val tokens = plain.split('\t').map { it.trim().trim('\r', '\n') }
            val portCodes = setOf("HUN", "KEL", "TXG", "KHH", "SUA")
            for (index in tokens.indices) {
                val portCode = tokens[index].uppercase(Locale.ROOT)
                if (portCode !in portCodes || index + 21 >= tokens.size) continue
                val visa = tokens[index + 1]
                if (!visa.contains(portCode, ignoreCase = true) || visa.length < 6) continue
                val fields = tokens.subList(index, index + 22)
                if (fields[4].isBlank() && fields[5].isBlank()) continue
                results.add(portFieldsToNews(fields, feed))
            }
        }
        if (results.isEmpty()) throw IllegalStateException("港口数据未解析出船舶记录（XML/HTML文本格式均未匹配）")
        return results
    }

    private fun portFieldsToNews(fields: List<String>, feed: NewsFeed): ParsedNews {
        val portCode = fields.getOrNull(0).orEmpty().uppercase(Locale.ROOT)
        val portName = when (portCode) {
            "KEL" -> "基隆港"
            "TXG" -> "台中港"
            "KHH" -> "高雄港"
            "HUN" -> "花莲港"
            "SUA" -> "苏澳港"
            else -> portCode + "港"
        }
        val status = fields.getOrNull(2).orEmpty()
        val chineseName = fields.getOrNull(4).orEmpty()
        val englishName = fields.getOrNull(5).orEmpty()
        val vessel = englishName.ifBlank { chineseName }.ifBlank { fields.getOrNull(3).orEmpty() }
        val actualTime = fields.getOrNull(12).orEmpty()
            .ifBlank { fields.getOrNull(11).orEmpty() }
            .ifBlank { fields.getOrNull(8).orEmpty() }
            .ifBlank { fields.getOrNull(9).orEmpty() }
        val title = portName + "船舶" + status + "：" + vessel +
            (if (chineseName.isNotBlank() && chineseName != vessel) "（" + chineseName + "）" else "")
        val summary = listOf(
            "港口：" + portName,
            "状态：" + status,
            "船型：" + fields.getOrNull(14).orEmpty(),
            "泊位：" + fields.getOrNull(7).orEmpty(),
            "前港：" + fields.getOrNull(18).orEmpty(),
            "下一港：" + fields.getOrNull(19).orEmpty(),
            "呼号：" + fields.getOrNull(20).orEmpty(),
            "IMO：" + fields.getOrNull(21).orEmpty(),
            "实际时间：" + actualTime
        ).filter { it.substringAfter("：").isNotBlank() }.joinToString("；")
        return ParsedNews(title, feed.url, summary, parseTaiwanDate(actualTime), feed.name, feed.category)
    }

    private fun parsePortXml(input: InputStream, feed: NewsFeed): List<ParsedNews> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        val results = mutableListOf<ParsedNews>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("ship", true)) {
                val shipDepth = parser.depth
                val xmlFields = linkedMapOf<String, String>()
                var child = parser.next()
                while (!(child == XmlPullParser.END_TAG && parser.depth == shipDepth && parser.name.equals("ship", true))) {
                    if (child == XmlPullParser.END_DOCUMENT) break
                    if (child == XmlPullParser.START_TAG && parser.depth == shipDepth + 1) {
                        val key = parser.name.lowercase(Locale.ROOT)
                        xmlFields[key] = parser.nextText().trim()
                    }
                    child = parser.next()
                }
                val vesselName = xmlFields["vessel_ename"].orEmpty()
                    .ifBlank { xmlFields["vessel_cname"].orEmpty() }
                    .ifBlank { xmlFields["vessel_no"].orEmpty() }
                if (vesselName.isNotBlank()) {
                    // Normalize the XML schema to the same field order used by the
                    // HTML/CSV fallback so every supported port gets identical output.
                    val normalized = listOf(
                        xmlFields["port"].orEmpty()
                            .ifBlank { xmlFields["harbor"].orEmpty() }
                            .ifBlank { xmlFields["harbour"].orEmpty() },
                        xmlFields["visa_no"].orEmpty(),
                        xmlFields["status"].orEmpty(),
                        xmlFields["vessel_no"].orEmpty(),
                        xmlFields["vessel_cname"].orEmpty(),
                        xmlFields["vessel_ename"].orEmpty(),
                        xmlFields["wharf_code"].orEmpty(),
                        xmlFields["wharf_name"].orEmpty(),
                        xmlFields["signal_dt"].orEmpty(),
                        xmlFields["eta_dt"].orEmpty(),
                        xmlFields["etd_dt"].orEmpty(),
                        xmlFields["leave_dt"].orEmpty(),
                        xmlFields["act_port_dt"].orEmpty(),
                        xmlFields["ship_type"].orEmpty(),
                        xmlFields["ship_type_name"].orEmpty(),
                        xmlFields["goal_arrival"].orEmpty(),
                        xmlFields["pbg_no"].orEmpty(),
                        xmlFields["pbg_name"].orEmpty(),
                        xmlFields["before_port"].orEmpty(),
                        xmlFields["next_port"].orEmpty(),
                        xmlFields["call_sign"].orEmpty(),
                        xmlFields["imo"].orEmpty()
                    )
                    results.add(portFieldsToNews(normalized, feed))
                }
            }
            event = parser.next()
        }
        if (results.isEmpty()) throw IllegalStateException("港口XML未解析出船舶记录")
        return results
    }

    private fun isRelevant(feed: NewsFeed, title: String, summary: String): Boolean {
        if (feed.keywords.isEmpty()) return true
        val searchable = cleanFeedText(title + " " + summary)
        return feed.keywords.any { searchable.contains(it, ignoreCase = true) }
    }

    private fun resolveLink(baseUrl: String, candidate: String): String {
        if (candidate.isBlank()) return ""
        return try {
            URL(URL(baseUrl), candidate.trim()).toString()
        } catch (_: Exception) {
            candidate.trim()
        }
    }

    private fun cleanFeedText(value: String): String =
        Html.fromHtml(
            value.replace("<![CDATA[", "").replace("]]>", ""),
            Html.FROM_HTML_MODE_COMPACT
        ).toString().replace(Regex("\\s+"), " ").trim()

    private fun parseRocDate(value: String): Long {
        val parts = value.split(".")
        if (parts.size != 3) return 0L
        return try {
            val year = parts[0].toInt() + 1911
            val month = parts[1].toInt()
            val day = parts[2].toInt()
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Taipei")
            }.parse("%04d-%02d-%02d".format(Locale.US, year, month, day))?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun parseTaiwanDate(value: String): Long {
        if (value.isBlank()) return 0L
        return try {
            SimpleDateFormat("M/d/yyyy h:mm:ss a", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Taipei")
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }


    private fun downloadCableStatus(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.58 Android Public Data Collector")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾海缆状态 HTTP $code")
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val rowPattern = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val cellPattern = Regex("""<td\b[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val results = mutableListOf<ParsedNews>()
            var currentCable = ""
            rowPattern.findAll(html).forEach { row ->
                val cells = cellPattern.findAll(row.groupValues[1]).map { cleanFeedText(it.groupValues[1]) }.toList()
                val eventDate: String
                val fault: String
                val route: String
                val repair: String
                if (cells.size >= 6) {
                    currentCable = cells[1]
                    eventDate = cells[2]
                    fault = cells[3]
                    route = cells[4]
                    repair = cells[5]
                } else if (cells.size == 4 && currentCable.isNotBlank()) {
                    eventDate = cells[0]
                    fault = cells[1]
                    route = cells[2]
                    repair = cells[3]
                } else {
                    return@forEach
                }
                if (currentCable.isBlank() || eventDate.isBlank() || fault.isBlank()) return@forEach
                val title = "海缆故障｜" + currentCable + "｜" + eventDate
                val summary = "障碍发生日期：" + eventDate +
                    "；故障情形：" + fault +
                    (if (route.isNotBlank()) "；替代路由：" + route else "") +
                    (if (repair.isNotBlank()) "；预计修复/处置：" + repair else "") +
                    "；状态页：" + feed.url
                results.add(
                    ParsedNews(
                        title,
                        feed.url,
                        summary,
                        parseRocSlashDate(eventDate),
                        feed.name,
                        feed.category
                    )
                )
            }
            if (results.isEmpty()) throw IllegalStateException("台湾数位发展部海缆故障表未解析出记录")
            return results
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadEnergyCsv(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.58 Android Public Data Collector")
            setRequestProperty("Accept", "text/csv,text/plain,*/*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾能源统计 CSV HTTP $code")
            val lines = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
            if (lines.size < 2) throw IllegalStateException("天然气供需CSV没有数据行")
            val headers = parseCsvLine(lines.first().removePrefix("\uFEFF")).map { it.trim() }
            fun column(name: String): Int {
                val index = headers.indexOf(name)
                if (index < 0) throw IllegalStateException("天然气CSV缺少字段：" + name)
                return index
            }
            val dateIndex = column("日期(年/月)")
            val unitIndex = column("單位").let { if (it >= 0) it else column("单位") }
            val supplyIndex = column("天然氣供給_合計(數值)")
            val domesticIndex = column("天然氣供給_自產量(數值)")
            val importIndex = column("天然氣供給_進口量(數值)")
            val consumptionIndex = column("天然氣消費_合計(數值)")
            val records = mutableListOf<ParsedNews>()
            lines.drop(1).forEach { line ->
                if (line.isBlank()) return@forEach
                val fields = parseCsvLine(line)
                val month = fields.getOrNull(dateIndex).orEmpty().trim()
                if (!month.matches(Regex("""\d{6}"""))) return@forEach
                val yearMonth = month.substring(0, 4) + "-" + month.substring(4, 6)
                val unit = fields.getOrNull(unitIndex).orEmpty().ifBlank { "千立方公尺" }
                val supply = fields.getOrNull(supplyIndex).orEmpty()
                val domestic = fields.getOrNull(domesticIndex).orEmpty()
                val imported = fields.getOrNull(importIndex).orEmpty()
                val consumption = fields.getOrNull(consumptionIndex).orEmpty()
                val title = "台湾天然气供需｜" + yearMonth
                val summary = "天然气供给合计：" + supply + " " + unit +
                    "；进口量：" + imported + " " + unit +
                    "；自产品：" + domestic + " " + unit +
                    "；消费合计：" + consumption + " " + unit
                val timestamp = try {
                    SimpleDateFormat("yyyy-MM", Locale.US).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Taipei")
                    }.parse(yearMonth)?.time ?: 0L
                } catch (_: Exception) { 0L }
                records.add(ParsedNews(title, feed.url, summary, timestamp, feed.name, feed.category))
            }
            if (records.isEmpty()) throw IllegalStateException("天然气CSV未解析出有效月份")
            return records.sortedByDescending { it.publishedAt }.take(36)
        } finally {
            connection.disconnect()
        }
    }


    private fun downloadEnergySupplyCsv(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.58 Android Public Data Collector")
            setRequestProperty("Accept", "text/csv,text/plain,*/*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾能源供给 CSV HTTP $code")
            val lines = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
            if (lines.size < 2) throw IllegalStateException("能源供给CSV没有数据行")
            val headers = parseCsvLine(lines.first().removePrefix("\uFEFF")).map { it.trim() }
            fun column(name: String): Int {
                val index = headers.indexOf(name)
                if (index < 0) throw IllegalStateException("能源供给CSV缺少字段：" + name)
                return index
            }
            val dateIndex = column("日期(年/月)")
            val totalIndex = column("能源總供給(數值)")
            val coalIndex = column("能源總供給_煤及煤產品(數值)")
            val oilIndex = column("能源總供給_原油及石油產品(數值)")
            val gasIndex = column("能源總供給_天然氣(數值)")
            val importedIndex = column("進口能源_合計(數值)")
            val importedCoalIndex = column("進口能源_煙煤-燃料煤(數值)")
            val importedOilIndex = column("進口能源_原油(數值)")
            val importedProductsIndex = column("進口能源_石油產品(數值)")
            val importedLngIndex = column("進口能源_液化天然氣(數值)")
            val records = mutableListOf<ParsedNews>()
            lines.drop(1).forEach { line ->
                if (line.isBlank()) return@forEach
                val fields = parseCsvLine(line)
                val month = fields.getOrNull(dateIndex).orEmpty().trim()
                if (!month.matches(Regex("""\d{6}"""))) return@forEach
                val yearMonth = month.substring(0, 4) + "-" + month.substring(4, 6)
                val unit = fields.getOrNull(1).orEmpty().ifBlank { "千公噸油當量" }
                fun value(index: Int) = fields.getOrNull(index).orEmpty()
                val summary = "能源總供給：" + value(totalIndex) + " " + unit +
                    "；煤及煤產品：" + value(coalIndex) +
                    "；原油及石油產品：" + value(oilIndex) +
                    "；天然氣：" + value(gasIndex) +
                    "；進口能源合計：" + value(importedIndex) +
                    "；進口燃料煤：" + value(importedCoalIndex) +
                    "；進口原油：" + value(importedOilIndex) +
                    "；進口石油產品：" + value(importedProductsIndex) +
                    "；進口液化天然氣：" + value(importedLngIndex)
                val timestamp = try {
                    SimpleDateFormat("yyyy-MM", Locale.US).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Taipei")
                    }.parse(yearMonth)?.time ?: 0L
                } catch (_: Exception) { 0L }
                records.add(
                    ParsedNews(
                        "台湾能源供给结构｜" + yearMonth,
                        feed.url,
                        summary,
                        timestamp,
                        feed.name,
                        feed.category
                    )
                )
            }
            if (records.isEmpty()) throw IllegalStateException("能源供给CSV未解析出有效月份")
            return records.sortedByDescending { it.publishedAt }.take(36)
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadTaiwanPortStatsCsv(feed: NewsFeed): List<ParsedNews> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.60 Android Public Data Collector")
            setRequestProperty("Accept", "text/csv,text/plain,*/*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("台湾港口统计 CSV HTTP $code")
            val bytes = connection.inputStream.use { it.readBytes() }
            val utf8 = String(bytes, Charsets.UTF_8)
            val text = if (utf8.contains('\uFFFD')) String(bytes, Charset.forName("Big5")) else utf8
            val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
            if (lines.size < 2) throw IllegalStateException("台湾港口统计CSV没有数据行")
            val headers = parseCsvLine(lines.first().removePrefix("\uFEFF")).map { it.trim() }
            if (headers.size < 3) throw IllegalStateException("台湾港口统计CSV字段不足")
            val rows = lines.drop(1).mapNotNull { line ->
                val fields = parseCsvLine(line)
                val month = fields.getOrNull(0).orEmpty().trim()
                if (!month.matches(Regex("\\d{6}")) || fields.size < 3) null else fields
            }
            if (rows.isEmpty()) throw IllegalStateException("台湾港口统计CSV未解析出有效月份")
            val records = rows.mapNotNull { fields ->
                val month = fields[0].trim()
                val port = fields.getOrNull(1).orEmpty().trim()
                if (port.isBlank()) return@mapNotNull null
                val yearMonth = month.substring(0, 4) + "-" + month.substring(4, 6)
                val timestamp = try {
                    SimpleDateFormat("yyyy-MM", Locale.US).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Taipei")
                    }.parse(yearMonth)?.time ?: 0L
                } catch (_: Exception) { 0L }
                val detail = headers.zip(fields).drop(2)
                    .filter { it.second.isNotBlank() }
                    .joinToString("；") { it.first + "：" + it.second }
                val title = (if (feed.type == NewsFeedType.TAIWAN_CARGO_STATS_CSV) "台湾港口货运量" else "台湾港口船舶艘次与吨位") +
                    "｜" + yearMonth + "｜" + port
                ParsedNews(title, feed.url, "统计月份：" + yearMonth + "；港口：" + port + "；" + detail,
                    timestamp, feed.name, feed.category)
            }
            if (records.isEmpty()) throw IllegalStateException("台湾港口统计CSV未生成记录")
            // Keep one year of all port-level monthly records; this preserves trend context
            // without flooding the mobile timeline with decades of archived rows.
            return records.sortedByDescending { it.publishedAt }.take(96)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val value = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val character = line[index]
            when {
                character == '"' && quoted && index + 1 < line.length && line[index + 1] == '"' -> {
                    value.append('"')
                    index++
                }
                character == '"' -> quoted = !quoted
                character == ',' && !quoted -> {
                    fields.add(value.toString())
                    value.setLength(0)
                }
                else -> value.append(character)
            }
            index++
        }
        fields.add(value.toString())
        return fields
    }

    private fun parseRocSlashDate(value: String): Long {
        val parts = value.trim().split("/")
        if (parts.size != 3) return 0L
        return try {
            val year = parts[0].toInt() + 1911
            val month = parts[1].toInt()
            val day = parts[2].toInt()
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Taipei")
            }.parse("%04d-%02d-%02d".format(Locale.US, year, month, day))?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun downloadJimuNews(sourceName: String): List<ParsedNews> {
        val requestTime = System.currentTimeMillis()
        val firstHash = md5("hbrb-app-amc\$" + requestTime)
        val token = md5("h5Client-id\$" + firstHash + "\$" + requestTime)
        val body = "focusNo=5&publishFlag=1&pageNo=1&pageSize=20&column=1476"
        val connection = (URL("https://yth.ctdsb.net/amc/client/listContentByColumn").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Referer", "https://www.ctdsb.net/")
            setRequestProperty("token", token)
            setRequestProperty("requestTime", requestTime.toString())
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("极目新闻 API HTTP $code")
            val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            if (root.optInt("suc") != 1) throw IllegalStateException("极目新闻 API 返回失败")
            val rows = root.optJSONObject("data")?.optJSONArray("contentList") ?: return emptyList()
            val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
            val result = mutableListOf<ParsedNews>()
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                if (item.optInt("contentType") !in setOf(5, 6, 9, 11)) continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val created = item.optString("creationTime")
                val published = item.optString("publishDetailedTime").ifBlank { created }
                val time = try {
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                    }.parse(published)?.time ?: 0L
                } catch (_: Exception) { 0L }
                if (time < cutoff) continue
                val contentId = item.optLong("contentId")
                val channelId = item.optInt("channelId", 1476)
                val month = created.take(7).replace("-", "")
                val rawLink = if (contentId > 0L && month.length == 6) {
                    "/c${channelId}_${month}/${contentId}.html"
                } else item.optString("shareUrl")
                val link = when {
                    rawLink.startsWith("http://") || rawLink.startsWith("https://") -> rawLink
                    rawLink.startsWith("/") -> "https://www.ctdsb.net$rawLink"
                    else -> ""
                }
                if (link.isBlank()) continue
                val summary = item.optString("summarySth")
                    .ifBlank { item.optString("summary") }
                    .ifBlank { item.optString("introduction") }
                result.add(ParsedNews(title, link, summary, time, item.optString("source").ifBlank { sourceName }, "区域新闻"))
            }
            return result
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeLink(link: String): String =
        Uri.parse(link).buildUpon().fragment(null).build().toString().trimEnd('/')

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        patterns.forEach { pattern ->
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) { }
        }
        return 0L
    }

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
}
