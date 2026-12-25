package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private data class Source(val name: String, val url: String, val type: String, val enabled: Boolean = true)
private data class Entry(val title: String, val url: String, val source: String, val published: Long, val collected: Long)

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(12)
    private val sources = mutableListOf<Source>()
    private val entries = mutableListOf<Entry>()
    private val sourceViews = mutableMapOf<String, TextView>()
    private lateinit var root: LinearLayout
    private lateinit var sourcePanel: LinearLayout
    private lateinit var timelinePanel: LinearLayout
    private lateinit var progressText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var sourceCount: TextView
    private lateinit var timelineCount: TextView
    private var running = false
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        buildUi()
        renderSources()
        renderTimeline()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float = 14f, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        root.addView(label("ATLAS OSINT", 23f, true))
        root.addView(label("通用公开信息接入 · 高速采集 · 新旧时间线", 13f))
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        sourceCount = label("来源 0", 14f, true)
        timelineCount = label("内容 0", 14f, true)
        top.addView(sourceCount, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(timelineCount, LinearLayout.LayoutParams(0, -2, 1f))
        val add = Button(this).apply { text = "＋ 接入来源"; setOnClickListener { showAddSource() } }
        top.addView(add)
        root.addView(top)

        root.addView(label("采集进度", 16f, true))
        progressText = label("空闲 · 手动极速刷新（最多 12 个来源同时采集）", 12f)
        root.addView(progressText)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(8)))
        statusText = label("等待添加来源。支持 RSS/Atom、JSON/API、XML、网页、Sitemap 和公开文件链接。", 12f)
        root.addView(statusText)

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val refresh = Button(this).apply {
            text = "手动刷新"
            setOnClickListener { startCollection() }
        }
        actions.addView(refresh, LinearLayout.LayoutParams(0, -2, 1f))
        val stop = Button(this).apply {
            text = "停止"
            setOnClickListener {
                running = false
                statusText.text = "已请求停止；正在结束当前网络请求。"
            }
        }
        actions.addView(stop, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)

        root.addView(label("已接入来源", 16f, true))
        val sourceScroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(150)) }
        sourcePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sourceScroll.addView(sourcePanel)
        root.addView(sourceScroll)

        root.addView(label("信息时间线 · 最新优先", 16f, true))
        val timelineScroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timelinePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        timelineScroll.addView(timelinePanel)
        root.addView(timelineScroll)
        setContentView(root)
    }

    private fun showAddSource() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val name = EditText(this).apply { hint = "来源名称（例如：机构名称）" }
        val url = EditText(this).apply {
            hint = "公开入口 URL"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val type = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("自动识别", "RSS/Atom", "JSON/API", "JSONL/NDJSON", "XML", "HTML网页", "Sitemap", "CSV/TSV", "GeoJSON", "KML", "iCalendar/ICS", "纯文本", "公开文件链接"))
        }
        box.addView(name); box.addView(url); box.addView(type)
        AlertDialog.Builder(this).setTitle("接入公开信息来源").setView(box)
            .setPositiveButton("保存") { _, _ ->
                val n = name.text.toString().trim().ifBlank { url.text.toString().trim() }
                val u = url.text.toString().trim()
                if (u.startsWith("https://") || u.startsWith("http://")) {
                    if (sources.none { it.url == u }) {
                        sources.add(Source(n, u, type.selectedItem.toString()))
                        saveState(); renderSources()
                        statusText.text = "来源已保存：$n"
                    } else statusText.text = "该来源 URL 已存在"
                } else statusText.text = "请输入有效的 HTTP/HTTPS 公开入口"
            }.setNegativeButton("取消", null).show()
    }

    private fun renderSources() {
        sourcePanel.removeAllViews()
        sourceViews.clear()
        sourceCount.text = "来源 ${sources.size}"
        if (sources.isEmpty()) sourcePanel.addView(label("尚未添加来源。点击“接入来源”添加公开入口。", 13f))
        sources.forEach { s ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(label("${s.name} · ${s.type}", 14f, true))
            row.addView(label(s.url, 11f))
            val state = label(if (s.enabled) "待采集" else "已停用", 11f)
            sourceViews[s.url] = state
            row.addView(state)
            val controls = LinearLayout(this)
            controls.addView(Button(this).apply {
                text = if (s.enabled) "停用" else "启用"
                setOnClickListener {
                    val i = sources.indexOfFirst { it.url == s.url }
                    if (i >= 0) sources[i] = sources[i].copy(enabled = !sources[i].enabled)
                    saveState(); renderSources()
                }
            })
            controls.addView(Button(this).apply {
                text = "删除"
                setOnClickListener {
                    sources.removeAll { it.url == s.url }; saveState(); renderSources()
                }
            })
            row.addView(controls)
            sourcePanel.addView(row)
            sourcePanel.addView(View(this).apply { setBackgroundColor(0x22000000); layoutParams = LinearLayout.LayoutParams(-1, dp(1)) })
        }
    }

    private fun startCollection() {
        if (running) { statusText.text = "手动刷新正在进行"; return }
        val targets = sources.filter { it.enabled }
        if (targets.isEmpty()) { statusText.text = "没有启用的指定来源"; return }

        running = true
        progressBar.progress = 0
        val done = AtomicInteger(0)
        val added = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val total = targets.size
        progressText.text = "正在刷新 0/$total · 12 路并发"
        statusText.text = "正在并行采集已指定来源；每个来源完成后立即更新结果。"

        targets.forEach { source ->
            sourceViews[source.url]?.text = "等待连接…"
            pool.execute {
                try {
                    val found = collect(source)
                    var inserted = 0
                    synchronized(entries) {
                        found.asSequence().filter { it.url.isNotBlank() }.forEach { incoming ->
                            val index = entries.indexOfFirst { it.url == incoming.url }
                            if (index < 0) {
                                entries.add(incoming)
                                inserted++
                            } else {
                                val previous = entries[index]
                                entries[index] = incoming.copy(
                                    published = incoming.published.takeIf { it > 0L }
                                        ?: previous.published,
                                    collected = maxOf(incoming.collected, previous.collected)
                                )
                            }
                        }
                    }
                    added.addAndGet(inserted)
                    handler.post {
                        sourceViews[source.url]?.text = "完成 · 解析 ${found.size} 条，新增 $inserted 条"
                        renderTimeline()
                    }
                } catch (e: Exception) {
                    failed.incrementAndGet()
                    handler.post {
                        sourceViews[source.url]?.text = "失败 · ${e.message ?: "连接错误"}"
                    }
                } finally {
                    val finished = done.incrementAndGet()
                    handler.post {
                        progressBar.progress = finished * 100 / total
                        progressText.text = "手动刷新进度 $finished/$total（${progressBar.progress}%）"
                        statusText.text = "已完成 $finished/$total · 新增 ${added.get()} · 失败 ${failed.get()}"
                        if (finished == total) {
                            running = false
                            saveState()
                            progressText.text = "本轮手动刷新完成 · $finished/$total"
                            statusText.text = "刷新结束：新增 ${added.get()} 条，失败 ${failed.get()} 个来源。"
                        }
                    }
                }
            }
        }
    }

    private fun collect(source: Source): List<Entry> {
        val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.39 (public-source-collector)")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/json, application/xml, text/xml, text/html, */*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val contentType = connection.contentType.orEmpty()
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) throw IllegalStateException("HTTP $code，但响应正文为空")
            val parsed = parseSource(source, body)
            if (parsed.isEmpty()) throw IllegalStateException("HTTP $code；正文 ${body.length} 字符；类型 $contentType；解析结果为零，请检查格式与字段")
            return parsed
        } finally { connection.disconnect() }
    }

    private fun parseSource(source: Source, body: String): List<Entry> {
        val now = System.currentTimeMillis()
        val out = mutableListOf<Entry>()
        val type = source.type
        val xmlDoc = Jsoup.parse(body, source.url, org.jsoup.parser.Parser.xmlParser())

        fun local(element: org.jsoup.nodes.Element): String =
            element.tag().localName().lowercase(Locale.ROOT)

        fun firstText(element: org.jsoup.nodes.Element, names: Set<String>): String =
            element.getAllElements().firstOrNull { it !== element && local(it) in names }
                ?.text()?.trim().orEmpty()

        fun resolveLink(raw: String): String {
            val value = raw.trim()
            if (value.isBlank()) return ""
            return try { URL(URL(source.url), value).toString() } catch (_: Exception) { "" }
        }

        // RSS 2.0, RSS 1.0/RDF, Atom, and Sitemap are XML feeds with
        // different element layouts. Match namespace-local names rather
        // than relying on a single CSS selector or a particular prefix.
        if (type in setOf("RSS/Atom", "自动识别", "XML", "Sitemap")) {
            val all = xmlDoc.getAllElements()
            val sitemapMode = type == "Sitemap" ||
                all.any { local(it) == "urlset" || local(it) == "sitemapindex" }
            val records = if (sitemapMode) {
                all.filter { local(it) == "url" || local(it) == "sitemap" }
            } else {
                all.filter { local(it) == "item" || local(it) == "entry" }
            }

            records.forEach { node ->
                val title = firstText(node, setOf("title", "name", "headline"))
                val summary = firstText(node, setOf("description", "summary", "subtitle"))
                val linkElement = node.getAllElements().firstOrNull {
                    it !== node && local(it) == "link"
                }
                val rawLink = if (linkElement == null) "" else
                    linkElement.attr("href").ifBlank { linkElement.text() }
                val link = if (rawLink.isNotBlank()) resolveLink(rawLink)
                    else resolveLink(firstText(node, setOf("loc", "url")))
                val dateText = firstText(node, setOf(
                    "pubdate", "published", "updated", "date", "created", "issued"
                ))
                val finalTitle = title.ifBlank { summary }.ifBlank { link }
                if (link.startsWith("http") && (finalTitle.isNotBlank() || sitemapMode)) {
                    out.add(Entry(finalTitle, link, source.name, parseDate(dateText, now), now))
                }
            }

            // Some feeds expose links and titles at an RDF/container level;
            // this fallback also prevents a valid XML response being treated
            // as an empty parse merely because its item wrapper differs.
            if (out.isEmpty() && type != "Sitemap") {
                val titles = all.filter { local(it) == "title" }.map { it.text().trim() }.filter { it.isNotBlank() }
                val links = all.filter { local(it) == "link" }.map {
                    resolveLink(it.attr("href").ifBlank { it.text() })
                }.filter { it.startsWith("http") }
                links.forEachIndexed { index, link ->
                    val title = titles.getOrNull(index)?.takeIf { it.isNotBlank() } ?: link
                    out.add(Entry(title, link, source.name, now, now))
                }
            }
        }

        if (type == "JSON/API" || (type == "自动识别" && out.isEmpty() &&
                (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")))) {
            collectJson(JSONTokenerCompat.parse(body), source, now, out)
        }
        if (type == "网页" || type == "HTML网页" ||
            (type == "自动识别" && out.isEmpty() && !body.trimStart().startsWith("<"))) {
            Jsoup.parse(body, source.url).select("a[href]").forEach { a ->
                val href = a.absUrl("href")
                val title = a.text().trim()
                if (href.startsWith("http") && title.length > 12 && href != source.url) {
                    out.add(Entry(title, href, source.name, now, now))
                }
            }
        }
        if (type == "JSONL/NDJSON") {
            body.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                try { collectJson(JSONTokenerCompat.parse(line), source, now, out) } catch (_: Exception) { }
            }
        }
        if (type == "CSV/TSV") {
            val rows = body.lineSequence().filter { it.isNotBlank() }.toList()
            if (rows.size > 1) {
                val delimiter = if (rows.first().contains("\t")) "\t" else ","
                val headers = rows.first().split(delimiter).map { it.trim().trim('"').lowercase(Locale.ROOT) }
                val titleIndex = headers.indexOfFirst { it in setOf("title", "name", "headline", "标题", "名称") }
                val linkIndex = headers.indexOfFirst { it in setOf("url", "link", "uri", "链接", "网址") }
                if (titleIndex >= 0 && linkIndex >= 0) rows.drop(1).forEach { row ->
                    val cells = row.split(delimiter).map { it.trim().trim('"') }
                    val title = cells.getOrNull(titleIndex).orEmpty()
                    val link = cells.getOrNull(linkIndex).orEmpty()
                    if (title.isNotBlank() && link.startsWith("http")) out.add(Entry(title, link, source.name, now, now))
                }
            }
        }
        if (type == "KML") {
            xmlDoc.getAllElements().filter { local(it) == "placemark" }.forEach { mark ->
                val title = firstText(mark, setOf("name"))
                if (title.isNotBlank()) out.add(Entry(title, source.url + "#place-" + title.hashCode(), source.name, now, now))
            }
        }
        if (type == "iCalendar/ICS") {
            body.split("BEGIN:VEVENT").drop(1).forEach { block ->
                val title = block.lineSequence().firstOrNull { it.startsWith("SUMMARY:") }?.substringAfter(":")?.trim().orEmpty()
                val link = block.lineSequence().firstOrNull { it.startsWith("URL:") }?.substringAfter(":")?.trim().orEmpty()
                if (title.isNotBlank()) out.add(Entry(title, link.ifBlank { source.url + "#event-" + title.hashCode() }, source.name, now, now))
            }
        }
        if (type == "纯文本") {
            Regex("https?://[^\\s<>\\\"]+").findAll(body).forEach { match ->
                val link = match.value.trimEnd('.', ',')
                out.add(Entry(link, link, source.name, now, now))
            }
        }
        return out.distinctBy { it.url }.take(500)
    }

    private fun collectJson(value: Any?, source: Source, now: Long, out: MutableList<Entry>) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJson(value.opt(i), source, now, out)
            is JSONObject -> {
                val title = value.optString("title").ifBlank { value.optString("name") }
                val link = value.optString("url").ifBlank { value.optString("link") }
                if (title.isNotBlank() && link.startsWith("http")) out.add(Entry(title, link, source.name, now, now))
                val keys = value.keys()
                while (keys.hasNext()) collectJson(value.opt(keys.next()), source, now, out)
            }
        }
    }

    private fun parseDate(value: String, fallback: Long): Long {
        if (value.isBlank()) return fallback
        val patterns = listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd")
        for (p in patterns) try { return SimpleDateFormat(p, Locale.US).parse(value)?.time ?: continue } catch (_: Exception) {}
        return fallback
    }

    private fun renderTimeline() {
        timelinePanel.removeAllViews()
        val sorted = synchronized(entries) { entries.sortedByDescending { if (it.published > 0) it.published else it.collected } }
        timelineCount.text = "内容 ${sorted.size}"
        if (sorted.isEmpty()) {
            timelinePanel.addView(label("时间线暂时为空。采集到的新内容会自动显示在这里。", 13f))
            return
        }
        sorted.take(1000).forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            card.addView(label(item.title, 14f, true))
            card.addView(label("${item.source} · 发布时间 ${dateFormat.format(Date(item.published))}", 11f))
            card.addView(label("采集时间 ${dateFormat.format(Date(item.collected))}", 10f))
            card.addView(TextView(this).apply {
                text = item.url
                textSize = 11f
                setTextColor(0xff1769aa.toInt())
                setOnClickListener {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(item.url)))
                }
            })
            timelinePanel.addView(card)
            timelinePanel.addView(View(this).apply { setBackgroundColor(0x22000000); layoutParams = LinearLayout.LayoutParams(-1, dp(1)) })
        }
    }

    private fun saveState() {
        val sourceArray = JSONArray()
        sources.forEach { sourceArray.put(JSONObject().put("name", it.name).put("url", it.url).put("type", it.type).put("enabled", it.enabled)) }
        val entryArray = JSONArray()
        entries.forEach { entryArray.put(JSONObject().put("title", it.title).put("url", it.url).put("source", it.source).put("published", it.published).put("collected", it.collected)) }
        getSharedPreferences("atlas_store", MODE_PRIVATE).edit()
            .putString("sources", sourceArray.toString()).putString("entries", entryArray.toString()).apply()
    }

    private fun loadState() {
        val prefs = getSharedPreferences("atlas_store", MODE_PRIVATE)
        try {
            val a = JSONArray(prefs.getString("sources", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                sources.add(Source(o.optString("name"), o.optString("url"), o.optString("type"), o.optBoolean("enabled", true)))
            }
            val e = JSONArray(prefs.getString("entries", "[]"))
            for (i in 0 until e.length()) {
                val o = e.getJSONObject(i)
                entries.add(Entry(o.optString("title"), o.optString("url"), o.optString("source"), o.optLong("published"), o.optLong("collected")))
            }
        } catch (_: Exception) { }

        // Seed the requested Reuters English feed once. The marker remains set
        // if the user later deletes the source, so it will not silently return.
        if (!prefs.getBoolean("reuters_english_seeded", false)) {
            val reutersFeed = "https://news.google.com/rss/search?q=site%3Areuters.com&hl=en-US&gl=US&ceid=US%3Aen"
            if (sources.none { it.url == reutersFeed }) {
                sources.add(Source("Reuters · English", reutersFeed, "RSS/Atom"))
            }
            prefs.edit().putBoolean("reuters_english_seeded", true).apply()
            saveState()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) pool.shutdownNow()
    }
}

private object JSONTokenerCompat {
    fun parse(text: String): Any = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)
}
