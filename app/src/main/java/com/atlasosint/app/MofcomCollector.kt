package com.atlasosint.app

import org.jsoup.Jsoup
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors

internal data class MofcomItem(
    val source: String, val title: String, val link: String,
    val summary: String, val publishedAt: Long
)
internal data class MofcomResult(val items: List<MofcomItem>, val visitedPages: Int, val failedPages: Int)

/** Direct crawler for official MOFCOM pages, catalogues and statistics portals. */
internal class MofcomCollector {
    private data class Seed(val label: String, val url: String)
    private data class PageResult(val items: List<MofcomItem>, val links: List<Seed>, val failed: Boolean)

    private val seeds = buildList {
        listOf(
            "https://www.mofcom.gov.cn/zwgk/",
            "https://www.mofcom.gov.cn/zwgk/zcfb/index.html",
            "https://www.mofcom.gov.cn/zwgk/zcjd/index.html",
            "https://www.mofcom.gov.cn/zwgk/gztz/index.html",
            "https://www.mofcom.gov.cn/zcfb/index.html",
            "https://www.mofcom.gov.cn/zcjd/index.html",
            "https://www.mofcom.gov.cn/zctj/index.html",
            "https://www.mofcom.gov.cn/tj/sjtj/index.html",
            "https://www.mofcom.gov.cn/tj/qttj/index.html",
            "https://www.mofcom.gov.cn/zfxxgk/",
            "https://www.mofcom.gov.cn/zqyj/zcfgzqyj/index.html",
            "https://www.mofcom.gov.cn/swzcfg/zt/swfgk/index.html",
            "https://www.mofcom.gov.cn/zfxxgk/zc/gz/index.html",
            "https://www.mofcom.gov.cn/wg/index.html",
            "https://www.mofcom.gov.cn/ggfw/index.html"
        ).forEach { add(Seed("商务部政务公开", it)) }

        add(Seed("商务部开放数据", "https://opendata.mofcom.gov.cn/front/data"))
        (1..4).forEach { add(Seed("商务部开放数据", "https://opendata.mofcom.gov.cn/front/data?t=" + it)) }
        (1..6).forEach { add(Seed("商务部开放数据", "https://opendata.mofcom.gov.cn/front/data?s=" + it)) }
        add(Seed("商务部开放数据", "https://opendata.mofcom.gov.cn/front/dataMap"))
        add(Seed("商务部开放数据", "https://opendata.mofcom.gov.cn/front/dataindex"))

        listOf(
            "https://data.mofcom.gov.cn/",
            "https://data.mofcom.gov.cn/gnmy/shrzgm.shtml",
            "https://data.mofcom.gov.cn/hwmy/imexmonth.shtml",
            "https://data.mofcom.gov.cn/hwmy/imexyear.shtml",
            "https://data.mofcom.gov.cn/hwmy/imexTradeMethod.shtml",
            "https://data.mofcom.gov.cn/hwmy/imexComType.shtml",
            "https://data.mofcom.gov.cn/hwmy/imexCountry.shtml",
            "https://data.mofcom.gov.cn/hwmy/composition.shtml",
            "https://data.mofcom.gov.cn/fwmy/overtheyears.shtml",
            "https://data.mofcom.gov.cn/fwmy/monthly.shtml",
            "https://data.mofcom.gov.cn/fwmy/classificationannual.shtml",
            "https://data.mofcom.gov.cn/fwmy/classificationmonthly.shtml",
            "https://data.mofcom.gov.cn/lywz/inmr.shtml",
            "https://data.mofcom.gov.cn/lywz/insty.shtml",
            "https://data.mofcom.gov.cn/lywz/imex.shtml",
            "https://data.mofcom.gov.cn/lywz/forie.shtml",
            "https://data.mofcom.gov.cn/lywz/topten.shtml",
            "https://data.mofcom.gov.cn/tzhz/fordirinvest.shtml",
            "https://data.mofcom.gov.cn/tzhz/forlaborcoop.shtml",
            "https://data.mofcom.gov.cn/tzhz/forengineerstac.shtml",
            "https://data.mofcom.gov.cn/gbtj/table.shtml",
            "https://data.mofcom.gov.cn/zhtj/gdp.shtml",
            "https://data.mofcom.gov.cn/list/zxtj/1/cateinfo.html",
            "https://data.mofcom.gov.cn/channel/about.shtml",
            "https://price.mofcom.gov.cn/"
        ).forEach { add(Seed("商务数据中心", it)) }

        // Overseas investment / foreign-trade public service platform and
        // MOFCOM specialist portals discovered from the Ministry's own links.
        listOf(
            "https://fec.mofcom.gov.cn/",
            "https://fec.mofcom.gov.cn/index.shtml",
            "https://fec.mofcom.gov.cn/channel/sitemap.shtml",
            "https://fec.mofcom.gov.cn/list/xwdt/szyw/1/cateinfo.html",
            "https://fec.mofcom.gov.cn/list/xwdt/tpxw/1/cateinfo.html",
            "https://fec.mofcom.gov.cn/list/xwdt/xwdtqtzx/1/cateinfo.html",
            "https://fec.mofcom.gov.cn/channel/gbzn.shtml",
            "https://fec.mofcom.gov.cn/channel/ydyl.shtml",
            "https://fec.mofcom.gov.cn/channel/zcfg.shtml",
            "https://fec.mofcom.gov.cn/channel/tzcj.shtml",
            "https://fec.mofcom.gov.cn/channel/dwmy.shtml",
            "https://fec.mofcom.gov.cn/channel/tjsj.shtml",
            "https://fec.mofcom.gov.cn/channel/fxff.shtml",
            "https://fec.mofcom.gov.cn/channel/crjfw.shtml",
            "https://fec.mofcom.gov.cn/channel/jrfw.shtml",
            "https://fec.mofcom.gov.cn/channel/ssfw.shtml",
            "https://fec.mofcom.gov.cn/channel/flfw.shtml",
            "https://fec.mofcom.gov.cn/channel/qyxy.shtml",
            "https://fec.mofcom.gov.cn/channel/kjfw.shtml",
            "https://fec.mofcom.gov.cn/channel/bzfw.shtml",
            "https://fec.mofcom.gov.cn/channel/zscq.shtml",
            "https://fec.mofcom.gov.cn/channel/hybg.shtml",
            "https://fec.mofcom.gov.cn/channel/zxbs.shtml",
            "https://fec.mofcom.gov.cn/channel/gfpt.html",
            "https://www.mofcom.gov.cn/fzlm/zwjsjgyz/index.html",
            "https://www.mofcom.gov.cn/fzlm/zwjsjgxyfz/index.html",
            "https://exportcontrol.mofcom.gov.cn/",
            "https://cacs.mofcom.gov.cn/",
            "https://hzf.mofcom.gov.cn/",
            "https://hzs.mofcom.gov.cn/",
            "https://wms.mofcom.gov.cn/",
            "https://dzsws.mofcom.gov.cn/",
            "https://cws.mofcom.gov.cn/",
            "https://scyxs.mofcom.gov.cn/",
            "https://yzs.mofcom.gov.cn/",
            "https://fta.mofcom.gov.cn/",
            "https://xwfbh.mofcom.gov.cn/front/data"
        ).forEach { add(Seed("商务部直属及海外综合服务平台", it)) }
    }.distinctBy { it.url }

    private val contentMarkers = listOf("/art/", "/article/", "/front/data/detail", "/list/", "/detail", "/news/", "/content/")

    fun collect(): MofcomResult {
        val pool = Executors.newFixedThreadPool(6)
        try {
            val visited = LinkedHashSet<String>()
            val collected = mutableListOf<MofcomItem>()
            var pending = seeds
            var failed = 0
            while (pending.isNotEmpty() && visited.size < 480) {
                val batch = pending.filter { isOfficial(it.url) && visited.add(it.url) }
                    .take((480 - visited.size).coerceAtLeast(0))
                if (batch.isEmpty()) break
                val futures = pool.invokeAll(batch.map { seed -> Callable { fetch(seed) } })
                val next = LinkedHashMap<String, Seed>()
                futures.forEach { future ->
                    try {
                        val page = future.get()
                        if (page.failed) failed++
                        collected.addAll(page.items)
                        page.links.forEach { if (it.url !in visited) next.putIfAbsent(it.url, it) }
                    } catch (_: Exception) { failed++ }
                }
                pending = next.values.toList()
            }
            val items = collected.filter { it.title.isNotBlank() && it.link.isNotBlank() }
                .groupBy { it.link }
                .values.map { group -> group.maxByOrNull { it.summary.length }!! }
                .sortedByDescending { it.publishedAt }
            return MofcomResult(items, visited.size, failed)
        } finally { pool.shutdownNow() }
    }

    private fun fetch(seed: Seed): PageResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(seed.url).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 12000
            connection.readTimeout = 18000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.25 Android")
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
            if (connection.responseCode !in 200..299) throw IOException("HTTP " + connection.responseCode)
            val responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (seed.url.contains("/front/data/jsonData")) {
                val payload = org.json.JSONObject(responseText)
                val data = payload.opt("data")
                val dataText = when (data) {
                    is org.json.JSONObject -> data.toString(2)
                    is org.json.JSONArray -> data.toString(2)
                    else -> data?.toString().orEmpty()
                }
                val hasData = dataText.isNotBlank() && dataText != "\\"\\"" && dataText != "null"
                val apiItems = if (hasData) listOf(
                    MofcomItem(seed.label, seed.label, seed.url, dataText.take(1800), 0L)
                ) else emptyList()
                return PageResult(apiItems, emptyList(), false)
            }
            val doc = Jsoup.parse(responseText, seed.url)
            val bodyText = doc.body()?.text().orEmpty()
            val title = doc.selectFirst("h1, .article-title, .title, title")?.text()?.trim()
                ?.takeIf { it.length > 4 } ?: doc.title().trim()
            val summary = doc.selectFirst("article, .TRS_Editor, .article-content, .article, .content, #zoom, main")
                ?.text()?.take(1200).orEmpty().ifBlank { bodyText.take(600) }
            val pageDate = dateFrom(bodyText)
            val items = mutableListOf<MofcomItem>()
            if (isContentPage(seed.url) && title.length > 4) {
                items.add(MofcomItem(label(seed.url, seed.label), title, seed.url, summary, pageDate))
            }
            val discovered = LinkedHashMap<String, Seed>()
            doc.select("a[href]").forEach { a ->
                val href = a.absUrl("href").substringBefore("#").trim()
                val text = a.text().replace(Regex("\\s+"), " ").trim()
                if (text.length !in 5..180 || text in setOf("首页", "更多", "下一页", "上一页", "登录", "注册")) return@forEach
                if (!isOfficial(href) || !isContentLink(href)) return@forEach
                val context = a.parent()?.parent()?.text()?.replace(Regex("\\s+"), " ")?.take(500).orEmpty().ifBlank { text }
                val date = dateFrom(context).takeIf { it > 0 } ?: pageDate
                val category = label(href, seed.label)
                items.add(MofcomItem(category, text, href, context, date))
                if (!isDownloadLink(href)) discovered.putIfAbsent(href, Seed(category, href))
            }
            if (seed.url.contains("/front/data/detail")) {
                val id = Regex("[?&]id=([^&]+)").find(seed.url)?.groupValues?.get(1)
                if (!id.isNullOrBlank() && (bodyText.contains("API", true) || bodyText.contains("数据接口") || bodyText.contains("XML"))) {
                    val apiUrl = "https://" + URL(seed.url).host + "/front/data/jsonData?id=" + id
                    discovered.putIfAbsent(apiUrl, Seed("商务部开放数据 API · " + title, apiUrl))
                }
            }
            doc.select("table").forEachIndexed { index, table ->
                val tableText = table.text().replace(Regex("\\s+"), " ").trim()
                if (tableText.length >= 35) {
                    val tableTitle = table.selectFirst("caption, th")?.text()?.trim()
                        ?.takeIf { it.length > 3 } ?: (title + " · 数据表 " + (index + 1))
                    items.add(MofcomItem(seed.label, tableTitle, seed.url, tableText.take(1600), pageDate))
                }
            }
            PageResult(items, discovered.values.toList(), false)
        } catch (_: Exception) {
            PageResult(emptyList(), emptyList(), true)
        } finally { connection?.disconnect() }
    }

    private fun isOfficial(url: String): Boolean = try {
        val host = URL(url).host.lowercase(Locale.ROOT)
        (host == "mofcom.gov.cn" || host.endsWith(".mofcom.gov.cn")) &&
            (url.startsWith("https://") || url.startsWith("http://"))
    } catch (_: Exception) { false }

    private fun isDownloadLink(url: String): Boolean = try {
        val path = URL(url).path.lowercase(Locale.ROOT)
        listOf(".pdf", ".doc", ".docx", ".xls", ".xlsx", ".csv", ".xml", ".zip").any { path.endsWith(it) }
    } catch (_: Exception) { false }

    private fun isContentLink(url: String): Boolean = try {
        val path = URL(url).path.lowercase(Locale.ROOT)
        isDownloadLink(url) || contentMarkers.any { path.contains(it) } ||
            path.endsWith(".html") || path.endsWith(".shtml") || path.contains("/front/data")
    } catch (_: Exception) { false }

    private fun isContentPage(url: String): Boolean = try {
        val path = URL(url).path.lowercase(Locale.ROOT)
        contentMarkers.any { path.contains(it) } ||
            (path.endsWith(".html") && !path.endsWith("index.html")) ||
            (path.endsWith(".shtml") && !path.endsWith("index.shtml"))
    } catch (_: Exception) { false }

    private fun label(url: String, fallback: String): String {
        val host = try { URL(url).host.lowercase(Locale.ROOT) } catch (_: Exception) { "" }
        return when {
            host.startsWith("opendata.") -> "商务部开放数据"
            host.startsWith("data.") -> "商务数据中心"
            host.startsWith("price.") -> "商务部商品价格"
            url.contains("/zcjd/") -> "商务部政策解读"
            url.contains("/zcfb/") -> "商务部政策发布"
            url.contains("/tj/") -> "商务部统计信息"
            url.contains("/wg/") -> "对外经贸文告"
            host.endsWith(".mofcom.gov.cn") -> "商务部直属机构公开信息"
            else -> fallback
        }
    }

    private fun dateFrom(text: String): Long {
        val match = Regex("(20\\d{2})[-年/.](\\d{1,2})[-月/.](\\d{1,2})日?([ T]\\d{1,2}:\\d{2}(:\\d{2})?)?")
            .find(text) ?: return 0L
        val value = match.value.replace("年", "-").replace("月", "-").replace("日", "")
            .replace("/", "-").replace(".", "-").replace("T", " ").trim()
        for (pattern in listOf("yyyy-M-d HH:mm:ss", "yyyy-M-d HH:mm", "yyyy-M-d")) {
            val format = SimpleDateFormat(pattern, Locale.CHINA).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Shanghai")
            }
            val parsed = format.parse(value, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
