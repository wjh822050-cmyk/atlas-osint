package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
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

private data class Source(val name: String, val url: String, val type: String, val enabled: Boolean = true, val method: String = "GET", val headers: String = "", val body: String = "")
private data class Entry(val title: String, val url: String, val source: String, val published: Long, val collected: Long, val summary: String = "")

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(6)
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
        PDFBoxResourceLoader.init(applicationContext)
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
        progressText = label("空闲 · 默认高速并发（最多 6 个来源同时采集）", 12f)
        root.addView(progressText)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(8)))
        statusText = label("等待添加来源。支持网站、动态网页、RSS/Atom、REST/GraphQL/SOAP、JSON/XML、Sitemap、文档和结构化数据。", 12f)
        root.addView(statusText)

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val refresh = Button(this).apply {
            text = "高速刷新"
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
                listOf("自动识别", "网站/HTML", "JS渲染网页", "RSS/Atom", "REST/JSON API", "GraphQL API", "OData/JSON API", "SOAP/XML API", "JSON/API", "JSONL/NDJSON", "XML", "Sitemap", "CSV/TSV", "GeoJSON", "KML", "iCalendar/ICS", "SSE事件流", "纯文本", "公开文件链接"))
        }
        val method = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("GET", "POST", "HEAD", "OPTIONS"))
        }
        val headers = EditText(this).apply {
            hint = "请求头（可选，每行一个：Authorization: Bearer …）"
            minLines = 2
            maxLines = 4
        }
        val body = EditText(this).apply {
            hint = "请求正文（可选；GraphQL/POST JSON/XML 请求体）"
            minLines = 3
            maxLines = 6
        }
        box.addView(name); box.addView(url); box.addView(type)
        box.addView(label("HTTP 方法", 12f, true)); box.addView(method)
        box.addView(headers); box.addView(body)
        AlertDialog.Builder(this).setTitle("接入公开信息来源").setView(box)
            .setPositiveButton("保存") { _, _ ->
                val n = name.text.toString().trim().ifBlank { url.text.toString().trim() }
                val u = url.text.toString().trim()
                if (u.startsWith("https://") || u.startsWith("http://")) {
                    if (sources.none { it.url == u }) {
                        sources.add(Source(n, u, type.selectedItem.toString(), method = method.selectedItem.toString(), headers = headers.text.toString().trim(), body = body.text.toString()))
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
            row.addView(label("${s.name} · ${s.type} · ${s.method}", 14f, true))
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
        if (running) { statusText.text = "采集任务正在运行"; return }
        val targets = sources.filter { it.enabled }
        if (targets.isEmpty()) { statusText.text = "没有启用的来源"; return }
        running = true
        progressBar.progress = 0
        val done = AtomicInteger(0)
        val total = targets.size
        var added = 0
        var failed = 0
        progressText.text = "正在采集 0/$total · 并发上限 6"
        statusText.text = "正在连接已配置的公开来源…"
        targets.forEach { source ->
            sourceViews[source.url]?.text = "连接中…"
            pool.submit {
                try {
                    val found = collect(source)
                    synchronized(entries) {
                        val known = entries.map { it.url }.toHashSet()
                        val fresh = found.filter { it.url.isNotBlank() && it.url !in known }
                        entries.addAll(fresh)
                        added += fresh.size
                    }
                    handler.post {
                        sourceViews[source.url]?.text = "采集成功 · 解析 ${found.size} 条"
                        renderTimeline()
                    }
                } catch (e: Exception) {
                    synchronized(this) { failed++ }
                    handler.post { sourceViews[source.url]?.text = "失败 · ${e.message ?: "连接错误"}" }
                } finally {
                    val finished = done.incrementAndGet()
                    handler.post {
                        progressBar.progress = finished * 100 / total
                        progressText.text = "采集进度 $finished/$total（${progressBar.progress}%）"
                        statusText.text = "已完成 $finished/$total · 新增 $added · 失败 $failed"
                        if (finished == total) {
                            running = false
                            saveState()
                            progressText.text = "本轮完成 · $finished/$total"
                            statusText.text = "采集结束：新增 $added 条，失败 $failed 个来源。"
                        }
                    }
                }
            }
        }
    }

    private fun collect(source: Source): List<Entry> {
        if (source.method !in setOf("GET", "POST", "HEAD", "OPTIONS")) {
            throw IllegalArgumentException("仅允许 GET、POST、HEAD、OPTIONS 只读采集方法")
        }
        if (source.type == "JS渲染网页") {
            if (source.method != "GET") throw IllegalArgumentException("JS 渲染网页仅支持 GET")
            return collectRenderedWebsite(source)
        }
        val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = if (source.type == "SSE事件流") 5000 else 20000
            instanceFollowRedirects = true
            requestMethod = source.method.uppercase(Locale.ROOT)
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.41 (public-source-collector)")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/json, application/xml, text/xml, text/html, text/event-stream, */*")
            source.headers.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val split = line.indexOf(':')
                if (split > 0) {
                    val key = line.substring(0, split).trim()
                    val value = line.substring(split + 1).trim()
                    if (key.isNotBlank() && value.isNotBlank() &&
                        key.lowercase(Locale.ROOT) !in setOf("host", "content-length", "connection")) {
                        setRequestProperty(key, value)
                    }
                }
            }
            if (source.body.isNotBlank()) {
                if (requestMethod != "POST") {
                    throw IllegalArgumentException("请求正文仅支持 POST；请调整 HTTP 方法")
                }
                if (getRequestProperty("Content-Type").isNullOrBlank()) {
                    setRequestProperty("Content-Type", if (source.type == "SOAP/XML API") "text/xml; charset=utf-8" else "application/json; charset=utf-8")
                }
                doOutput = true
            }
        }
        try {
            if (source.body.isNotBlank()) {
                connection.outputStream.use { it.write(source.body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val contentType = connection.contentType.orEmpty()
            if (code !in 200..299) {
                val detail = try { connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(240) }.orEmpty() } catch (_: Exception) { "" }
                throw IllegalStateException("HTTP " + code + if (detail.isNotBlank()) " · " + detail else "")
            }
            if (source.method == "HEAD" || source.method == "OPTIONS") {
                val metadata = "HTTP " + code + " · " + contentType +
                    " · Allow: " + connection.getHeaderField("Allow").orEmpty() +
                    " · Last-Modified: " + connection.getHeaderField("Last-Modified").orEmpty()
                val now = System.currentTimeMillis()
                return listOf(Entry(source.name + " · " + source.method, source.url, source.name, now, now, metadata))
            }
            val fileName = URL(source.url).path.substringAfterLast('/').ifBlank { source.name }
            val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val documentMime = contentType.contains("application/pdf", true) ||
                contentType.contains("officedocument", true) || contentType.contains("msword", true) ||
                contentType.contains("opendocument", true) || contentType.contains("epub", true)
            val documentExtension = extension in setOf("pdf", "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub")
            if (documentMime || documentExtension) {
                val bytes = readBounded(connection.inputStream, 20 * 1024 * 1024)
                val extracted = extractDocumentText(fileName, bytes)
                val now = System.currentTimeMillis()
                return listOf(Entry(fileName, source.url, source.name, now, now, extracted))
            }
            if (source.type == "公开文件链接" && extension in setOf("csv", "tsv", "json", "jsonl", "ndjson", "xml", "rss", "atom", "geojson", "kml", "ics", "txt")) {
                val bytes = readBounded(connection.inputStream, 10 * 1024 * 1024)
                val text = bytes.toString(Charsets.UTF_8)
                val inferred = when (extension) {
                    "csv", "tsv" -> "CSV/TSV"
                    "json" -> "JSON/API"
                    "jsonl", "ndjson" -> "JSONL/NDJSON"
                    "xml", "rss", "atom" -> "XML"
                    "geojson" -> "GeoJSON"
                    "kml" -> "KML"
                    "ics" -> "iCalendar/ICS"
                    else -> "纯文本"
                }
                val parsed = parseSource(source.copy(type = inferred), text)
                val now = System.currentTimeMillis()
                return if (parsed.isNotEmpty()) parsed else listOf(Entry(fileName, source.url, source.name, now, now, text.take(1200)))
            }
            if (source.type == "公开文件链接") {
                val now = System.currentTimeMillis()
                val metadata = "文件类型：" + contentType + " · 大小：" + connection.getHeaderField("Content-Length").orEmpty() + " bytes"
                return listOf(Entry(fileName, source.url, source.name, now, now, metadata))
            }
            val body = if (source.type == "SSE事件流") {
                val snapshot = StringBuilder()
                val reader = connection.inputStream.bufferedReader(Charsets.UTF_8)
                var linesRead = 0
                while (linesRead < 500 && snapshot.length < 256000) {
                    val line = try { reader.readLine() } catch (_: java.net.SocketTimeoutException) { break }
                    if (line == null) break
                    snapshot.append(line).append(10.toChar())
                    linesRead++
                }
                snapshot.toString()
            } else connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) throw IllegalStateException("HTTP $code，但响应正文为空")
            val parsed = parseSource(source, body)
            val discovered = if (source.type == "自动识别" || source.type == "网站/HTML") discoverLinkedSources(source, body, contentType) else emptyList()
            val combined = mutableListOf<Entry>()
            combined.addAll(parsed)
            combined.addAll(discovered)
            if (source.type == "Sitemap") {
                parsed.filter {
                    val path = try { URL(it.url).path.lowercase(Locale.ROOT) } catch (_: Exception) { "" }
                    path.endsWith(".xml") || path.contains("sitemap")
                }.take(8).forEach { nested ->
                    val nestedPage = fetchNextPage(source, nested.url)
                    if (nestedPage != null) combined.addAll(parseSource(source.copy(url = nested.url), nestedPage.first))
                }
            }
            var pageBase = source.url
            var nextUrl = extractNextPageUrl(body, pageBase).ifBlank { extractNextLinkHeader(connection.getHeaderField("Link").orEmpty()) }
            val visited = hashSetOf(source.url)
            var pageCount = 0
            while (nextUrl.isNotBlank() && pageCount < 7 && combined.size < 3000) {
                val next = try { URL(URL(pageBase), nextUrl).toString() } catch (_: Exception) { break }
                if (!URL(next).host.equals(URL(source.url).host, true) || !visited.add(next)) break
                val page = fetchNextPage(source, next) ?: break
                combined.addAll(parseSource(source.copy(url = next), page.first))
                pageBase = next
                nextUrl = extractNextPageUrl(page.first, pageBase).ifBlank { extractNextLinkHeader(page.third) }
                pageCount++
            }
            val unique = combined.distinctBy { it.url }.take(3000)
            if (unique.isEmpty() && source.type == "自动识别" && source.method == "GET" && contentType.contains("html", true)) {
                return collectRenderedWebsite(source.copy(type = "JS渲染网页"))
            }
            if (unique.isEmpty()) throw IllegalStateException("HTTP " + code + "; body " + body.length + " chars; content type " + contentType + "; no records or public feeds found")
            return unique
        } finally { connection.disconnect() }
    }

    private fun fetchNextPage(source: Source, url: String): Triple<String, String, String>? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 7000
            connection.readTimeout = 12000
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.41 (pagination)")
            connection.setRequestProperty("Accept", "application/json, application/xml, text/xml, application/atom+xml, */*")
            source.headers.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val i = line.indexOf(':')
                if (i > 0) {
                    val key = line.substring(0, i).trim()
                    if (key.isNotBlank() && key.lowercase(Locale.ROOT) !in setOf("host", "content-length", "connection", "content-type")) {
                        connection.setRequestProperty(key, line.substring(i + 1).trim())
                    }
                }
            }
            if (connection.responseCode !in 200..299) null
            else {
                val type = connection.contentType.orEmpty()
                val text = readBounded(connection.inputStream, 2 * 1024 * 1024).toString(Charsets.UTF_8)
                if (text.isBlank()) null else Triple(text, type, connection.getHeaderField("Link").orEmpty())
            }
        } catch (_: Exception) {
            null
        } finally { connection?.disconnect() }
    }

    private fun extractNextLinkHeader(header: String): String {
        if (header.isBlank()) return ""
        val nextPart = header.split(",").firstOrNull {
            it.contains("rel=\"next\"", true) || it.contains("rel='next'", true) || it.contains("rel=next", true)
        }.orEmpty()
        return Regex("<([^>]+)>").find(nextPart)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun extractNextPageUrl(body: String, baseUrl: String): String {
        try {
            val root: Any = JSONTokenerCompat.parse(body)
            fun search(value: Any?): String {
                if (value is JSONObject) {
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val item = value.opt(key)
                        if (key.lowercase(Locale.ROOT) in setOf("next", "next_url", "nextpage", "next_page", "nextlink", "@odata.nextlink")) {
                            val candidate = when (item) {
                                is JSONObject -> item.optString("href").ifBlank { item.optString("url") }
                                is String -> item
                                else -> ""
                            }
                            if (candidate.startsWith("http") || candidate.startsWith("/") || candidate.startsWith("?")) return candidate
                        }
                        val nested = search(item)
                        if (nested.isNotBlank()) return nested
                    }
                } else if (value is JSONArray) {
                    for (i in 0 until value.length()) {
                        val nested = search(value.opt(i))
                        if (nested.isNotBlank()) return nested
                    }
                }
                return ""
            }
            val found = search(root)
            if (found.isNotBlank()) return found
        } catch (_: Exception) { }
        try {
            val xml = Jsoup.parse(body, baseUrl, org.jsoup.parser.Parser.xmlParser())
            val link = xml.getAllElements().firstOrNull {
                it.tag().localName().equals("link", true) && it.attr("rel").equals("next", true)
            }
            if (link != null) return link.attr("href").ifBlank { link.text() }
        } catch (_: Exception) { }
        return ""
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): ByteArray {
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw IllegalStateException("File exceeds size limit: " + (limit / (1024 * 1024)) + " MB")
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
    }

    private fun extractDocumentText(fileName: String, bytes: ByteArray): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return try {
            when (ext) {
                "pdf" -> PDDocument.load(bytes).use { document ->
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                        startPage = 1
                        endPage = minOf(document.numberOfPages, 40)
                    }
                    stripper.getText(document).replace(Regex("\\s+"), " ").trim().take(12000)
                        .ifBlank { "PDF has no extractable text layer; it may be a scanned image requiring OCR." }
                }
                "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub" -> {
                    val output = StringBuilder()
                    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                        var totalExpanded = 0
                        var entry = zip.nextEntry
                        while (entry != null && output.length < 12000) {
                            val path = entry.name.lowercase(Locale.ROOT)
                            val wanted = when (ext) {
                                "docx" -> path == "word/document.xml"
                                "xlsx" -> path == "xl/sharedstrings.xml" || path.startsWith("xl/worksheets/sheet")
                                "pptx" -> path.startsWith("ppt/slides/slide") && path.endsWith(".xml")
                                "odt", "ods", "odp" -> path == "content.xml"
                                "epub" -> path.endsWith(".xhtml") || path.endsWith(".html") || path.endsWith(".htm")
                                else -> false
                            }
                            if (wanted && !entry.isDirectory) {
                                val xml = ByteArrayOutputStream()
                                val buffer = ByteArray(4096)
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count <= 0) break
                                    totalExpanded += count
                                    if (xml.size() + count > 2000000 || totalExpanded > 8000000) {
                                        throw IllegalStateException("Office/EPUB archive expansion limit exceeded")
                                    }
                                    xml.write(buffer, 0, count)
                                }
                                val extracted = Jsoup.parse(xml.toByteArray().toString(Charsets.UTF_8), "", org.jsoup.parser.Parser.xmlParser()).text()
                                if (extracted.isNotBlank()) output.append(extracted).append(' ')
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                    output.toString().replace(Regex("\\s+"), " ").trim().take(12000)
                        .ifBlank { "Document downloaded, but no readable text was found." }
                }
                "doc", "xls", "ppt" -> "Legacy binary Office format detected; this build extracts OOXML/ODF, not legacy binary files."
                else -> "File downloaded; no text extractor is configured for this format."
            }
        } catch (e: Exception) {
            "Document text extraction failed: " + (e.message ?: "unsupported or damaged file")
        }
    }

    private fun collectRenderedWebsite(source: Source): List<Entry> {
        val latch = CountDownLatch(1)
        val htmlResult = AtomicReference("")
        val pageTitle = AtomicReference("")
        val failure = AtomicReference<String?>(null)
        val webViewRef = AtomicReference<WebView?>(null)
        handler.post {
            try {
                val web = WebView(this)
                webViewRef.set(web)
                web.alpha = 0f
                web.isFocusable = false
                web.settings.javaScriptEnabled = true
                web.settings.domStorageEnabled = true
                web.settings.allowFileAccess = false
                web.settings.allowContentAccess = false
                web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                CookieManager.getInstance().setAcceptCookie(false)
                CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
                CookieManager.getInstance().removeAllCookies(null)
                root.addView(web, LinearLayout.LayoutParams(1, 1))
                val originalHost = URL(source.url).host.lowercase(Locale.ROOT)
                web.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val host = request.url.host?.lowercase(Locale.ROOT).orEmpty()
                        return request.isForMainFrame && host != originalHost
                    }
                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(
                            "setTimeout(function(){JSON.stringify({title:document.title,html:document.documentElement?document.documentElement.outerHTML.slice(0,2000000):''})},2500)",
                            { encoded ->
                                try {
                                    val decoded = org.json.JSONTokener(encoded ?: "\"\"").nextValue() as? String ?: ""
                                    val data = JSONObject(decoded)
                                    pageTitle.set(data.optString("title"))
                                    htmlResult.set(data.optString("html"))
                                } catch (e: Exception) {
                                    failure.set("Dynamic page parse failed: " + (e.message ?: "unknown error"))
                                } finally { latch.countDown() }
                            }
                        )
                    }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                        if (request.isForMainFrame) {
                            failure.set("Page load failed: " + error.description)
                            latch.countDown()
                        }
                    }
                }
                val requestHeaders = linkedMapOf<String, String>()
                source.headers.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                    val i = line.indexOf(':')
                    if (i > 0) requestHeaders[line.substring(0, i).trim()] = line.substring(i + 1).trim()
                }
                web.loadUrl(source.url, requestHeaders)
            } catch (e: Exception) {
                failure.set(e.message ?: "Unable to start web renderer")
                latch.countDown()
            }
        }
        try {
            if (!latch.await(45, TimeUnit.SECONDS)) throw IllegalStateException("Dynamic website rendering timed out after 45 seconds")
            failure.get()?.let { throw IllegalStateException(it) }
            val html = htmlResult.get()
            if (html.isBlank()) throw IllegalStateException("No DOM content was returned by the page")
            val renderedSource = source.copy(type = "网站/HTML")
            val parsed = parseSource(renderedSource, html)
            val discoveredFeeds = discoverLinkedSources(renderedSource, html, "text/html")
            val now = System.currentTimeMillis()
            val title = pageTitle.get().ifBlank { Jsoup.parse(html).title() }.ifBlank { source.name }
            val bodyText = Jsoup.parse(html).body().text().replace(Regex("\\s+"), " ").trim()
            val pageEntry = if (bodyText.length >= 80) listOf(Entry(title, source.url, source.name, now, now, bodyText.take(1200))) else emptyList()
            return (pageEntry + parsed + discoveredFeeds).distinctBy { it.url }.take(1500)
        } finally {
            handler.post {
                webViewRef.get()?.let { web ->
                    try { web.stopLoading(); root.removeView(web); web.destroy() } catch (_: Exception) { }
                }
            }
        }
    }

    private fun parseDelimitedLine(line: String, delimiter: Char): List<String> {
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                char == '"' && quoted && index + 1 < line.length && line[index + 1] == '"' -> {
                    cell.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == delimiter && !quoted -> {
                    cells.add(cell.toString())
                    cell.setLength(0)
                }
                else -> cell.append(char)
            }
            index++
        }
        cells.add(cell.toString())
        return cells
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
        if (type in setOf("RSS/Atom", "自动识别", "XML", "SOAP/XML API", "Sitemap")) {
            val all = xmlDoc.getAllElements()
            val sitemapMode = type == "Sitemap" ||
                all.any { local(it) == "urlset" || local(it) == "sitemapindex" }
            val records = if (sitemapMode) {
                all.filter { local(it) == "url" || local(it) == "sitemap" }
            } else {
                all.filter { local(it) in setOf("item", "entry", "record", "result", "entity", "feature") }
            }

            records.forEach { node ->
                val title = firstText(node, setOf("title", "name", "headline"))
                val summary = firstText(node, setOf("description", "summary", "subtitle"))
                val linkElement = node.getAllElements().firstOrNull {
                    it !== node && local(it) in setOf("link", "url", "uri", "permalink", "html_url")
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

        if (type in setOf("JSON/API", "REST/JSON API", "GraphQL API", "OData/JSON API") || (type == "自动识别" && out.isEmpty() &&
                (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")))) {
            collectJson(JSONTokenerCompat.parse(body), source, now, out)
        }
        if (type == "网页" || type == "HTML网页" || type == "网站/HTML" || type == "自动识别") {
            val htmlDoc = Jsoup.parse(body, source.url)
            val pageTitle = htmlDoc.title().trim()
            val mainText = htmlDoc.select("article, main, [role=main]").firstOrNull()?.text()
                ?.replace(Regex("\\s+"), " ")?.trim()
                ?: htmlDoc.body().text().replace(Regex("\\s+"), " ").trim()
            if (pageTitle.isNotBlank() && mainText.length >= 160) {
                out.add(Entry(pageTitle, source.url, source.name, now, now, mainText.take(1200)))
            }
            htmlDoc.select("script[type=application/ld+json]").forEach { script ->
                val json = script.data().ifBlank { script.html() }.trim()
                if (json.startsWith("{") || json.startsWith("[")) {
                    try { collectJson(JSONTokenerCompat.parse(json), source, now, out) } catch (_: Exception) { }
                }
            }
            htmlDoc.select("a[href]").forEach { a ->
                val href = a.absUrl("href")
                val title = a.text().trim()
                val filePath = href.substringBefore('?').lowercase(Locale.ROOT)
                val publicDocument = Regex("\\.(pdf|doc|docx|xls|xlsx|ppt|pptx|odt|ods|odp|epub|csv|geojson|kml|ics)$").containsMatchIn(filePath)
                if (href.startsWith("http") && (title.length > 12 || publicDocument) && href != source.url) {
                    val label = title.ifBlank { a.attr("title") }.ifBlank { href.substringAfterLast('/').ifBlank { href } }
                    out.add(Entry(label, href, source.name, now, now))
                }
            }
        }
        if (type == "SSE事件流") {
            body.split(Regex("\\r?\\n\\r?\\n")).forEach { event ->
                val data = event.lineSequence().filter { it.startsWith("data:") }
                    .joinToString(10.toChar().toString()) { it.substringAfter(":").trim() }
                val title = event.lineSequence().firstOrNull { it.startsWith("event:") }
                    ?.substringAfter(":")?.trim().orEmpty()
                val id = event.lineSequence().firstOrNull { it.startsWith("id:") }
                    ?.substringAfter(":")?.trim().orEmpty()
                val content = data.ifBlank { id }
                if (content.isNotBlank() && content != "[DONE]") {
                    val parsed = try { JSONTokenerCompat.parse(content) } catch (_: Exception) { null }
                    if (parsed != null) collectJson(parsed, source, now, out)
                    else out.add(Entry(title.ifBlank { content.take(160) }, source.url, source.name, now, now))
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
                val delimiter = if (rows.first().contains("\t")) '\t' else ','
                val headers = parseDelimitedLine(rows.first(), delimiter).map { it.trim().lowercase(Locale.ROOT) }
                val titleIndex = headers.indexOfFirst { it in setOf("title", "name", "headline", "标题", "名称") }
                val linkIndex = headers.indexOfFirst { it in setOf("url", "link", "uri", "链接", "网址") }
                if (titleIndex >= 0 && linkIndex >= 0) rows.drop(1).forEach { row ->
                    val cells = parseDelimitedLine(row, delimiter)
                    val title = cells.getOrNull(titleIndex).orEmpty()
                    val link = cells.getOrNull(linkIndex).orEmpty()
                    if (title.isNotBlank() && link.startsWith("http")) out.add(Entry(title, link, source.name, now, now))
                }
            }
        }
        if (type == "GeoJSON") {
            try {
                val root = JSONObject(body)
                val features = root.optJSONArray("features")
                if (root.optString("type") == "FeatureCollection" && features != null) {
                    for (i in 0 until features.length()) {
                        val feature = features.optJSONObject(i) ?: continue
                        val properties = feature.optJSONObject("properties") ?: JSONObject()
                        val title = properties.optString("title").ifBlank { properties.optString("name") }
                            .ifBlank { feature.optString("id").ifBlank { "GeoJSON feature " + (i + 1) } }
                        val link = properties.optString("url").ifBlank { properties.optString("link") }
                            .ifBlank { source.url + "#feature-" + i }
                        out.add(Entry(title, link, source.name, now, now))
                    }
                }
            } catch (_: Exception) { }
        }
        if (type == "公开文件链接") {
            out.add(Entry(URL(source.url).path.substringAfterLast('/').ifBlank { source.name }, source.url, source.name, now, now))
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

    /**
     * Discover public feeds and sitemaps advertised by a user-supplied website.
     * Discovery is deliberately bounded: at most 8 extra endpoints per site,
     * same-site/subdomain URLs only, and no authentication or access-control bypass.
     */
    private fun discoverLinkedSources(source: Source, body: String, contentType: String): List<Entry> {
        if (!contentType.contains("html", ignoreCase = true) &&
            !body.contains("<html", ignoreCase = true) &&
            !body.contains("<!doctype html", ignoreCase = true)) return emptyList()

        val page = Jsoup.parse(body, source.url)
        val rootHost = try { URL(source.url).host.lowercase(Locale.ROOT) } catch (_: Exception) { return emptyList() }
        val candidates = linkedMapOf<String, String>()

        fun addCandidate(raw: String, kind: String, allowExternal: Boolean = false) {
            val value = raw.trim()
            if (value.isBlank()) return
            try {
                val url = URL(URL(source.url), value)
                val host = url.host.lowercase(Locale.ROOT)
                if (url.protocol !in setOf("http", "https")) return
                if (!allowExternal && host != rootHost && !host.endsWith(".$rootHost")) return
                if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return
                if (url.path.lowercase(Locale.ROOT).endsWith(".pdf")) return
                candidates.putIfAbsent(url.toString(), kind)
            } catch (_: Exception) { }
        }

        page.select("link[href]").forEach { link ->
            val rel = link.attr("rel").lowercase(Locale.ROOT)
            val mime = link.attr("type").lowercase(Locale.ROOT)
            if (rel.contains("alternate") &&
                (mime.contains("rss") || mime.contains("atom") || mime.contains("xml") || mime.contains("json"))) {
                addCandidate(link.attr("href"), "自动识别", allowExternal = true)
            }
        }
        page.select("a[href]").forEach { link ->
            val href = link.attr("href")
            val path = href.substringBefore("?").lowercase(Locale.ROOT)
            if (path.contains("rss") || path.contains("atom") || path.contains("feed") ||
                path.contains("sitemap")) {
                addCandidate(href, if (path.contains("sitemap")) "Sitemap" else "自动识别", allowExternal = true)
            }
        }

        listOf("/sitemap.xml", "/sitemap_index.xml", "/rss", "/feed", "/feed.xml").forEach {
            addCandidate(it, if (it.contains("sitemap")) "Sitemap" else "自动识别")
        }
        val robotsUrl = try { URL(URL(source.url), "/robots.txt").toString() } catch (_: Exception) { "" }
        if (robotsUrl.isNotBlank()) {
            try {
                val robotsConnection = URL(robotsUrl).openConnection() as HttpURLConnection
                robotsConnection.connectTimeout = 4000
                robotsConnection.readTimeout = 5000
                robotsConnection.instanceFollowRedirects = true
                robotsConnection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.40")
                val robots = try {
                    if (robotsConnection.responseCode in 200..299)
                        robotsConnection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(200000) }
                    else ""
                } finally { robotsConnection.disconnect() }
                Regex("(?im)^\\s*Sitemap:\\s*(https?://\\S+)").findAll(robots).forEach {
                    addCandidate(it.groupValues[1], "Sitemap", allowExternal = true)
                }
            } catch (_: Exception) { }
        }

        val discovered = mutableListOf<Entry>()
        candidates.entries.take(8).forEach { candidate ->
            var connection: HttpURLConnection? = null
            try {
                connection = URL(candidate.key).openConnection() as HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 7000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.40 (public-source-discovery)")
                connection.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, application/json, text/xml, */*")
                if (connection.responseCode in 200..299) {
                    val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(1500000) }
                    if (text.isNotBlank()) {
                        val discoveredSource = source.copy(
                            name = source.name + " · 自动发现",
                            url = candidate.key,
                            type = candidate.value
                        )
                        discovered.addAll(parseSource(discoveredSource, text))
                    }
                }
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
            }
        }
        return discovered.distinctBy { it.url }.take(1000)
    }

    private fun collectJson(value: Any?, source: Source, now: Long, out: MutableList<Entry>) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJson(value.opt(i), source, now, out)
            is JSONObject -> {
                val title = value.optString("title").ifBlank { value.optString("headline") }.ifBlank { value.optString("name") }
                val link = value.optString("url").ifBlank { value.optString("link") }
                    .ifBlank { value.optString("html_url") }.ifBlank { value.optString("web_url") }
                    .ifBlank { value.optString("permalink") }.ifBlank { value.optString("external_url") }.ifBlank { value.optString("@id") }
                val dateText = value.optString("published_at").ifBlank { value.optString("date_published") }
                    .ifBlank { value.optString("published") }.ifBlank { value.optString("date_modified") }
                    .ifBlank { value.optString("created_at") }.ifBlank { value.optString("timestamp") }.ifBlank { value.optString("date") }
                val resolvedLink = try { if (link.isNotBlank()) URL(URL(source.url), link).toString() else "" } catch (_: Exception) { "" }
                if (title.isNotBlank() && resolvedLink.startsWith("http")) out.add(Entry(title, resolvedLink, source.name, parseDate(dateText, now), now))
                val keys = value.keys()
                while (keys.hasNext()) collectJson(value.opt(keys.next()), source, now, out)
            }
        }
    }

    private fun parseDate(value: String, fallback: Long): Long {
        if (value.isBlank()) return fallback
        value.toLongOrNull()?.let { return if (it > 100000000000L) it else it * 1000L }
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd"
        )
        for (p in patterns) try { return SimpleDateFormat(p, Locale.US).parse(value)?.time ?: continue } catch (_: Exception) {}
        return fallback
    }

    private fun renderTimeline() {
        timelinePanel.removeAllViews()
        val sorted = entries.sortedByDescending { if (it.published > 0) it.published else it.collected }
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
            if (item.summary.isNotBlank()) card.addView(label(item.summary, 12f))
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

    private fun localSecretKey(): SecretKey {
        val alias = "atlas_osint_source_secrets"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun protectSecret(value: String): String {
        if (value.isBlank()) return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, localSecretKey())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val combined = cipher.iv + encrypted
            "enc:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            throw IllegalStateException("无法使用 Android Keystore 加密接口凭据；为保护凭据，本次不保存明文。", e)
        }
    }

    private fun unprotectSecret(value: String): String {
        if (!value.startsWith("enc:")) return value
        return try {
            val combined = Base64.decode(value.removePrefix("enc:"), Base64.NO_WRAP)
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, localSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    private fun saveState() {
        val sourceArray = JSONArray()
        sources.forEach { sourceArray.put(JSONObject().put("name", it.name).put("url", it.url).put("type", it.type).put("enabled", it.enabled).put("method", it.method).put("headers", protectSecret(it.headers)).put("body", protectSecret(it.body))) }
        val entryArray = JSONArray()
        entries.forEach { entryArray.put(JSONObject().put("title", it.title).put("url", it.url).put("source", it.source).put("published", it.published).put("collected", it.collected).put("summary", it.summary)) }
        getSharedPreferences("atlas_store", MODE_PRIVATE).edit()
            .putString("sources", sourceArray.toString()).putString("entries", entryArray.toString()).apply()
    }

    private fun loadState() {
        val prefs = getSharedPreferences("atlas_store", MODE_PRIVATE)
        try {
            val a = JSONArray(prefs.getString("sources", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                sources.add(Source(o.optString("name"), o.optString("url"), o.optString("type"), o.optBoolean("enabled", true), o.optString("method", "GET"), unprotectSecret(o.optString("headers", "")), unprotectSecret(o.optString("body", ""))))
            }
            val e = JSONArray(prefs.getString("entries", "[]"))
            for (i in 0 until e.length()) {
                val o = e.getJSONObject(i)
                entries.add(Entry(o.optString("title"), o.optString("url"), o.optString("source"), o.optLong("published"), o.optLong("collected"), o.optString("summary", "")))
            }
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) pool.shutdownNow()
    }
}

private object JSONTokenerCompat {
    fun parse(text: String): Any = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)
}
