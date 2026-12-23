package com.atlasosint.app

import android.content.Context
import android.text.Html
import android.text.Spanned
import android.text.style.URLSpan
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Locale

data class ObserverItem(val id: String, val section: String, val title: String, val link: String, val description: String, val publishedAt: Long)
data class ObserverRefreshResult(val success: Boolean, val added: Int, val pagesSucceeded: Int, val pagesFailed: Int, val message: String)

object ObserverFeedRepository {
    private const val PREFS = "observer_public_feed"
    private const val ITEMS = "observer_items"
    private const val BASE = "https://www.guancha.cn"
    private const val USER = "https://user.guancha.cn"
    private const val MAX_PAGES_PER_RUN = 20
    private const val MAX_FRONTIER = 5000
    private const val MAX_ITEMS = 20000
    private const val FRONTIER = "observer_frontier"
    private const val ROOT_CURSOR = "observer_root_cursor"

    private data class Page(val url: String, val section: String)
    private data class Parsed(val items: List<ObserverItem>, val next: List<Page>)

    // Chinese sections and official navigation URLs verified on the Observer homepage.
    private val sources = listOf(
        Page("$BASE/?s=dhshouye", "首页"),
        Page("$BASE/column/CaiJing?s=dhcaijing", "财经"),
        Page("$BASE/column/GuoJi·ZhanLue?s=dhguojizhanlue", "国际"),
        Page("$BASE/column/JunShi?s=dhjunshi", "军事"),
        Page("$BASE/column/qiche?s=dhqiche", "观出行"),
        Page("$BASE/column/GuanJinRong?s=dhguanjinrong", "观金融"),
        Page("$BASE/column/ChanJing?s=dhchanjing", "产经"),
        Page("$BASE/column/GongYe·KeJi?s=dhgongyekeji", "科技"),
        Page("$BASE/column/ChengShi?s=dhchengshi", "城事"),
        Page("$BASE/column/GuanJianKang", "观健康"),
        Page("$BASE/video/gczvideo/list.html", "视频"),
        Page("$BASE/XinShiDai", "新时代"),
        Page("$BASE/mainnews-gd/", "观察者头条"),
        Page("$BASE/mainnews-sp/", "专题"),
        Page("$BASE/xinzhi/index.html", "新知"),
        Page("$USER/?s=dhfengwen", "风闻"),
        Page("$BASE/about/sitemap.shtml", "站点地图")
    )

    private val lock = Any()

    fun readSaved(context: Context): List<ObserverItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                ObserverItem(o.optString("id"), o.optString("section"), o.optString("title"), o.optString("link"), o.optString("description"), o.optLong("publishedAt"))
            }.sortedByDescending { it.publishedAt }
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): ObserverRefreshResult = synchronized(lock) {
        val old = readSaved(context)
        val merged = LinkedHashMap<String, ObserverItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        val queue = ArrayDeque<Page>()
        val savedFrontier = runCatching {
            JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FRONTIER, "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        for (i in 0 until savedFrontier.length()) {
            val item = savedFrontier.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isNotBlank()) queue.addLast(Page(url, item.optString("section")))
        }
        // Rotate through section roots so archive pagination keeps advancing.
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rootStart = prefs.getInt(ROOT_CURSOR, 0).coerceIn(0, sources.lastIndex)
        val rootCount = minOf(5, sources.size)
        val roots = (0 until rootCount).map { sources[(rootStart + it) % sources.size] }
        roots.asReversed().forEach { root ->
            val rootUrl = normalize(root.url) ?: return@forEach
            if (queue.none { normalize(it.url) == rootUrl }) queue.addFirst(root)
        }
        prefs.edit().putInt(ROOT_CURSOR, (rootStart + rootCount) % sources.size).apply()
        val visited = HashSet<String>()
        var succeeded = 0
        val failures = mutableListOf<String>()
        val retry = ArrayDeque<Page>()
        var pagesProcessed = 0

        while (queue.isNotEmpty() && pagesProcessed < MAX_PAGES_PER_RUN) {
            val page = queue.removeFirst()
            val url = normalize(page.url) ?: continue
            if (!visited.add(url)) continue
            pagesProcessed++
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6500
                    readTimeout = 8500
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                    setRequestProperty("Accept", "text/html,application/xhtml+xml")
                    setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    failures += page.section + ": HTTP " + code
                    retry.addLast(page)
                }
                else {
                    val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parsePage(html, page.section)
                    parsed.items.forEach { merged.putIfAbsent(it.id, it) }
                    parsed.next.forEach { next ->
                        val nextUrl = normalize(next.url) ?: return@forEach
                        if (nextUrl !in visited && queue.none { normalize(it.url) == nextUrl }) queue.addLast(next.copy(url = nextUrl))
                    }
                    succeeded++
                }
            } catch (e: Exception) {
                failures += page.section + ": " + (e.message ?: e.javaClass.simpleName)
                retry.addLast(page)
            } finally {
                connection?.disconnect()
            }
        }

        // Keep every unprocessed and failed URL for the next run; never discard a
        // pagination branch just because this run reached its request budget.
        retry.forEach { queue.addLast(it) }
        val frontierJson = JSONArray()
        queue.distinctBy { normalize(it.url) }.take(MAX_FRONTIER).forEach { pending ->
            frontierJson.put(JSONObject().apply {
                put("url", pending.url)
                put("section", pending.section)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FRONTIER, frontierJson.toString())
            .apply()

        val sorted = merged.values.sortedByDescending { it.publishedAt }.take(MAX_ITEMS)
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("section", item.section); put("title", item.title)
                put("link", item.link); put("description", item.description); put("publishedAt", item.publishedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ITEMS, array.toString()).apply()
        val added = sorted.count { item -> old.none { it.id == item.id } }
        val failed = failures.size
        val message = when {
            failed == 0 -> "观察者网中文公开栏目更新成功"
            succeeded > 0 -> "观察者网部分栏目更新成功"
            else -> "观察者网本次更新失败，已保留本地资料"
        }
        ObserverRefreshResult(succeeded > 0, added, succeeded, failed, message)
    }

    private fun parsePage(html: String, section: String): Parsed {
        val sp = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)
        val spans = (sp as? Spanned)?.getSpans(0, sp.length, URLSpan::class.java)?.sortedBy { sp.getSpanStart(it) } ?: return Parsed(emptyList(), emptyList())
        val items = mutableListOf<ObserverItem>()
        val next = mutableListOf<Page>()
        spans.forEachIndexed { index, span ->
            val start = sp.getSpanStart(span)
            val end = sp.getSpanEnd(span)
            if (start < 0 || end <= start) return@forEachIndexed
            val href = normalize(span.url) ?: return@forEachIndexed
            val title = sp.subSequence(start, end).toString().replace(Regex("\\s+"), " ").trim()
            if (title.isBlank()) return@forEachIndexed
            if (isArticle(href)) {
                val nextStart = spans.getOrNull(index + 1)?.let { sp.getSpanStart(it) } ?: sp.length
                val excerpt = sp.subSequence(end, minOf(nextStart.coerceAtLeast(end), end + 900)).toString()
                val itemSection = if (href.contains("user.guancha.cn/main/content")) "风闻" else section
                items.add(ObserverItem(href, itemSection, title.take(300), href, clean(excerpt), date(href, excerpt)))
            } else if (isNext(href, title)) {
                next.add(Page(href, section))
            } else if (isTopic(href)) {
                next.add(Page(href, "风闻"))
            }
        }
        return Parsed(items.distinctBy { it.id }, next.distinctBy { it.url })
    }

    private fun isArticle(value: String): Boolean {
        val u = runCatching { URL(value) }.getOrNull() ?: return false
        if (u.host.equals("user.guancha.cn", true)) return u.path == "/main/content" && Regex("(^|&)id=\\d+").containsMatchIn(u.query.orEmpty())
        if (u.host.lowercase(Locale.ROOT) !in setOf("www.guancha.cn", "m.guancha.cn", "guancha.cn")) return false
        if (u.path.startsWith("/video/") && !u.path.endsWith("/list.html")) return true
        return Regex("/\\d{4}_\\d{2}_\\d{2}_\\d+\\.shtml$").containsMatchIn(u.path)
    }

    private fun isNext(value: String, label: String): Boolean {
        val u = runCatching { URL(value) }.getOrNull() ?: return false
        if (u.host.lowercase(Locale.ROOT) !in setOf("www.guancha.cn", "m.guancha.cn", "user.guancha.cn")) return false
        return (u.path.startsWith("/column/") && Regex("/\\d+$").containsMatchIn(u.path)) ||
            Regex("(^|&)(page|p)=\\d+").containsMatchIn(u.query.orEmpty()) ||
            (Regex("下一页|下页|更多|加载更多|下一批").containsMatchIn(label) && !isArticle(value))
    }

    private fun isTopic(value: String): Boolean {
        val u = runCatching { URL(value) }.getOrNull() ?: return false
        return u.host.equals("user.guancha.cn", true) && u.path == "/topic/post-list" && u.query.orEmpty().contains("topic_id=")
    }

    private fun normalize(value: String): String? {
        val raw = value.trim()
        if (raw.isBlank() || raw.startsWith("javascript:", true) || raw.startsWith("mailto:", true)) return null
        val absolute = when {
            raw.startsWith("https://", true) || raw.startsWith("http://", true) -> raw
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("/") && raw.startsWith("/main/") -> USER + raw
            raw.startsWith("/") -> BASE + raw
            else -> return null
        }
        return absolute.substringBefore('#')
    }

    private fun clean(value: String): String = value.replace(Regex("\\s+"), " ")
        .replace(Regex("(阅读\\s*\\d+|评论\\s*\\d+|收藏\\s*\\d+|赞\\s*\\d+).*"), "")
        .replace("[全文]", "").trim().take(500)

    private fun date(link: String, excerpt: String): Long {
        val m = Regex("(\\d{4})_(\\d{2})_(\\d{2})_\\d+").find(link)
        if (m != null) {
            val value = m.groupValues.drop(1).joinToString("-")
            return runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(value)?.time ?: 0L }.getOrDefault(0L)
        }
        val value = Regex("\\d{4}-\\d{2}-\\d{2}(?:\\s+\\d{2}:\\d{2})?").find(excerpt)?.value ?: return 0L
        for (pattern in listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd")) {
            try { return SimpleDateFormat(pattern, Locale.ROOT).parse(value)?.time ?: continue } catch (_: Exception) { }
        }
        return 0L
    }
}
