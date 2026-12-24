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

internal data class MofcomCollectedItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long
)

/**
 * Collects useful public listings from official Ministry of Commerce sites.
 * The app invokes this only after the user taps the manual refresh button.
 */
internal object MofcomCollector {
    val sources = listOf(
        "商务部·政策总览" to "https://www.mofcom.gov.cn/zcfb/index.html",
        "商务部·部令公告" to "https://www.mofcom.gov.cn/zcfb/blgg/index.html",
        "商务部·规范性文件" to "https://www.mofcom.gov.cn/zcfb/gfxwj/index.html",
        "商务部·综合政策" to "https://www.mofcom.gov.cn/zcfb/zhzc/index.html",
        "商务部·国内贸易管理" to "https://www.mofcom.gov.cn/zcfb/gnmygl/index.html",
        "商务部·稳外贸稳外资" to "https://www.mofcom.gov.cn/zcfb/wwmwwzzccs/index.html",
        "商务部·对外贸易管理" to "https://www.mofcom.gov.cn/zcfb/dwmygl/index.html",
        "商务部·服务贸易" to "https://www.mofcom.gov.cn/zcfb/fwmy/index.html",
        "商务部·公平贸易" to "https://www.mofcom.gov.cn/zcfb/gpmy/index.html",
        "商务部·外国投资管理" to "https://www.mofcom.gov.cn/zcfb/wgtzgl/index.html",
        "商务部·对外经济技术合作" to "https://www.mofcom.gov.cn/zcfb/dwjjjshz/index.html",
        "商务部·政务公开" to "https://www.mofcom.gov.cn/zwgk/",
        "商务部·部领导活动" to "https://www.mofcom.gov.cn/xwfb/bldhd/index.html",
        "商务部·日常新闻发布" to "https://www.mofcom.gov.cn/xwfb/rcxwfb/index.html",
        "商务部·新闻发言人谈话" to "https://www.mofcom.gov.cn/xwfb/xwfyrth/index.html",
        "商务部·司局负责人发布" to "https://www.mofcom.gov.cn/xwfb/sjfzrfb/index.html",
        "商务部·例行新闻发布会" to "https://www.mofcom.gov.cn/xwfb/lxxwfbh/index.html",
        "商务部·专题新闻发布会" to "https://www.mofcom.gov.cn/xwfb/ztxwfbh/index.html",
        "商务数据中心·统计资讯" to "https://data.mofcom.gov.cn/"
    )

    private val fullDate = Regex("20\\d{2}[-/.年]\\d{1,2}[-/.月]\\d{1,2}")
    private val shortDate = Regex("\\b\\d{1,2}-\\d{1,2}\\b")

    fun fetch(sourceName: String, sourceUrl: String): List<MofcomCollectedItem> {
        val connection = URL(sourceUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12000
        connection.readTimeout = 18000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.27 Android")
        connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        try {
            val finalUrl = connection.url.toString()
            connection.inputStream.use { input ->
                val document = Jsoup.parse(input, null, finalUrl)
                val results = LinkedHashMap<String, MofcomCollectedItem>()
                for (anchor in document.select("a[href]")) {
                    val title = anchor.text().replace(Regex("\\s+"), " ").trim()
                    if (title.length !in 6..180) continue

                    val articleUrl = anchor.absUrl("href").trim()
                    if (!isArticleUrl(articleUrl)) continue

                    val context = generateSequence(anchor as Element?) { it.parent() }
                        .take(6)
                        .firstOrNull { node ->
                            node.text().length <= 1200 &&
                                (fullDate.containsMatchIn(node.text()) || shortDate.containsMatchIn(node.text()))
                        } ?: anchor.parent() ?: anchor

                    val contextText = context.text().replace(Regex("\\s+"), " ").trim()
                    val dateText = fullDate.find(contextText)?.value
                        ?: shortDate.find(contextText)?.value.orEmpty()
                    val summary = contextText
                        .replace(title, "")
                        .replace(dateText, "")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .take(500)

                    results[articleUrl] = MofcomCollectedItem(
                        title = title,
                        link = articleUrl,
                        summary = summary,
                        publishedAt = parseDate(dateText)
                    )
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
        val trustedHost = host == "mofcom.gov.cn" ||
            host.endsWith(".mofcom.gov.cn") ||
            host == "gov.cn" ||
            host.endsWith(".gov.cn") ||
            host == "news.cn" ||
            host.endsWith(".news.cn")
        if (!trustedHost) return false
        val path = uri.path.orEmpty()
        return path.contains("/art/") ||
            path.contains("/article/") ||
            path.contains("/xwfbzt/") ||
            path.contains("/live/")
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val normalized = when {
            value.matches(Regex("20\\d{2}-\\d{1,2}-\\d{1,2}")) -> value
            value.matches(Regex("20\\d{2}/\\d{1,2}/\\d{1,2}")) -> value.replace('/', '-')
            value.matches(Regex("20\\d{2}年\\d{1,2}月\\d{1,2}日")) ->
                value.replace("年", "-").replace("月", "-").replace("日", "")
            value.matches(Regex("\\d{1,2}-\\d{1,2}")) ->
                SimpleDateFormat("yyyy", Locale.ROOT).format(Date()) + "-" + value
            else -> return 0L
        }
        val format = SimpleDateFormat("yyyy-M-d", Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return format.parse(normalized, ParsePosition(0))?.time ?: 0L
    }
}
