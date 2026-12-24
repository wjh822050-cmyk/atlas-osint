package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class MofcomCollectedItem(val title: String, val link: String, val summary: String, val publishedAt: Long, val hasPublishedTime: Boolean)

internal object MofcomCollector {
    val sources = listOf(
        "商务部·政策发布" to "https://www.mofcom.gov.cn/zcfb/index.html",
        "商务部·对外贸易管理" to "https://www.mofcom.gov.cn/zcfb/dwmygl/index.html",
        "商务部·公平贸易" to "https://www.mofcom.gov.cn/zcfb/gpmy/index.html",
        "商务部·外国投资管理" to "https://www.mofcom.gov.cn/zcfb/wgtzgl/index.html",
        "商务部·对外经济技术合作" to "https://www.mofcom.gov.cn/zcfb/dwjjjshz/index.html",
        "商务部·政务公开" to "https://www.mofcom.gov.cn/zfxxgk/index.html",
        "商务部·日常新闻发布" to "https://www.mofcom.gov.cn/xwfb/rcxwfb/index.html",
        "商务部·新闻发布总览" to "https://www.mofcom.gov.cn/xwfb/",
        "商务部·司局负责人发布" to "https://www.mofcom.gov.cn/xwfb/sjfzrfb/index.html",
        "商务部·例行新闻发布会" to "https://www.mofcom.gov.cn/xwfb/lxxwfbh/index.html",
        "商务部·专题新闻发布会" to "https://www.mofcom.gov.cn/xwfb/ztxwfbh/index.html",
        "商务数据中心·统计资讯" to "https://data.mofcom.gov.cn/"
    )

    private val fullDate = Regex("20\\d{2}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?")
    private val shortDate = Regex("\\b\\d{1,2}-\\d{1,2}\\b")

    fun fetch(sourceName: String, sourceUrl: String): List<MofcomCollectedItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.useCaches = false
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
        connection.setRequestProperty("Pragma", "no-cache")
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.28 Android")
        connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException("$sourceName HTTP $responseCode")
            val finalUrl = connection.url.toString()
            connection.inputStream.use { input ->
                val document = Jsoup.parse(input, null, finalUrl)
                val results = LinkedHashMap<String, MofcomCollectedItem>()
                for (anchor in document.select("a[href]")) {
                    val title = (anchor.text().ifBlank { anchor.attr("title") })
                        .replace(Regex("\\s+"), " ").trim()
                    if (title.length !in 6..180) continue
                    val articleUrl = anchor.absUrl("href").trim()
                    if (!isArticleUrl(articleUrl)) continue

                    val context = generateSequence(anchor as Element?) { it.parent() }
                        .take(7)
                        .firstOrNull { node ->
                            node.text().length <= 2000 &&
                                (fullDate.containsMatchIn(node.text()) || shortDate.containsMatchIn(node.text()))
                        } ?: anchor.parent() ?: anchor
                    val contextText = context.text().replace(Regex("\\s+"), " ").trim()
                    val dateText = fullDate.find(contextText)?.value ?: shortDate.find(contextText)?.value.orEmpty()
                    val summary = contextText.replace(title, "").replace(dateText, "")
                        .replace(Regex("\\s+"), " ").trim().take(500)
                    val parsedDate = parseDate(dateText)
                    results[articleUrl] = MofcomCollectedItem(title, articleUrl, summary, parsedDate.first, parsedDate.second)
                }
                return results.values.toList()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun isArticleUrl(value: String): Boolean {
        if (value.isBlank()) return false
        val uri = try { java.net.URI(value) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (uri.scheme !in setOf("http", "https")) return false
        val trustedHost = host == "mofcom.gov.cn" || host.endsWith(".mofcom.gov.cn")
        if (!trustedHost) return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val fileName = path.substringAfterLast('/')
        if (fileName in setOf("", "index.html", "index.shtml", "list.html", "more.html", "channel.html")) return false
        return path.contains("/art/") || path.contains("/article/") ||
            path.contains("/xwfbzt/") || path.contains("/live/") ||
            (path.endsWith(".html") && !fileName.startsWith("list"))
    }

    private fun parseDate(value: String): Pair<Long, Boolean> {
        if (value.isBlank()) return 0L to false
        val hasTime = Regex("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b").containsMatchIn(value)
        val normalized = value.replace("年", "-").replace("月", "-").replace("日", "")
            .replace('/', '-').replace('.', '-').trim()
        val patterns = if (hasTime) listOf("yyyy-M-d HH:mm:ss", "yyyy-M-d HH:mm") else listOf("yyyy-M-d")
        for (pattern in patterns) {
            val format = SimpleDateFormat(pattern, Locale.ROOT).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Shanghai")
            }
            val parsed = format.parse(normalized, ParsePosition(0))
            if (parsed != null) return parsed.time to hasTime
        }
        if (!hasTime && Regex("\\d{1,2}-\\d{1,2}").matches(normalized)) {
            val year = SimpleDateFormat("yyyy", Locale.ROOT).format(Date())
            return parseDate("$year-$normalized")
        }
        return 0L to false
    }
}