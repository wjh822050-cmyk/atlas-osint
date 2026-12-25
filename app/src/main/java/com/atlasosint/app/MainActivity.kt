package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.CompletionService
import java.util.concurrent.ExecutorCompletionService

data class FeedSource(val name: String, val url: String)
data class FeedItem(val title: String, val url: String, val summary: String, val published: Long, val source: String)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("atlas_store", MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(8)
    private val sources = mutableListOf<FeedSource>()
    private val articles = LinkedHashMap<String, FeedItem>()
    private lateinit var root: LinearLayout
    private lateinit var sourcePanel: LinearLayout
    private lateinit var articlePanel: LinearLayout
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var refreshButton: Button
    private var running = false
    private var completed = 0
    private var failed = 0
    private var total = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        buildScreen()
        renderSources()
        renderArticles()
        updateStatus()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(24))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 25f
            setTextColor(0xFF142033.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "公开信息时间线 · 手动采集"
            textSize = 14f
            setTextColor(0xFF657287.toInt())
            setPadding(0, dp(4), 0, dp(16))
        })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        refreshButton = Button(this).apply {
            text = "手动刷新"
            setOnClickListener { refreshAll() }
        }
        actions.addView(refreshButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        val add = Button(this).apply {
            text = "＋ 添加来源"
            setOnClickListener { showAddSourceDialog() }
        }
        actions.addView(add, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) })
        root.addView(actions)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(10) })
        status = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF657287.toInt())
            setPadding(0, dp(8), 0, dp(14))
        }
        root.addView(status)

        sectionTitle("已接入来源")
        sourcePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(sourcePanel)

        sectionTitle("公开信息时间线")
        articlePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(articlePanel)
    }

    private fun sectionTitle(value: String) {
        root.addView(TextView(this).apply {
            text = value
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF1E293B.toInt())
            setPadding(0, dp(14), 0, dp(8))
        })
    }

    private fun renderSources() {
        sourcePanel.removeAllViews()
        if (sources.isEmpty()) {
            sourcePanel.addView(emptyText("尚未添加来源。点击“添加来源”，输入 RSS / Atom 订阅地址。"))
            return
        }
        sources.forEachIndexed { index, source ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(4), dp(8))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(this).apply {
                text = source.name
                textSize = 14f
                setTextColor(0xFF1E293B.toInt())
            })
            info.addView(TextView(this).apply {
                text = source.url
                textSize = 10f
                setTextColor(0xFF778397.toInt())
                maxLines = 2
            })
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(this).apply {
                text = "移除"
                textSize = 11f
                setOnClickListener {
                    sources.removeAt(index)
                    saveSources()
                    renderSources()
                    updateStatus()
                }
            })
            sourcePanel.addView(row)
            sourcePanel.addView(divider())
        }
    }

    private fun renderArticles() {
        articlePanel.removeAllViews()
        if (articles.isEmpty()) {
            articlePanel.addView(emptyText("暂无消息。添加来源后，点击手动刷新开始采集。"))
            return
        }
        val ordered = articles.values.sortedByDescending { it.published }
        ordered.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFF172033.toInt())
            })
            val date = if (item.published > 0) SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(item.published)) else "时间未知"
            card.addView(TextView(this).apply {
                text = "${item.source}  ·  $date"
                textSize = 10f
                setTextColor(0xFF788497.toInt())
                setPadding(0, dp(4), 0, dp(6))
            })
            if (item.summary.isNotBlank()) card.addView(TextView(this).apply {
                text = item.summary
                textSize = 12f
                setTextColor(0xFF4B5563.toInt())
                maxLines = 3
            })
            card.setOnClickListener {
                try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(item.url))) }
                catch (_: Exception) { Toast.makeText(this, "无法打开原文链接", Toast.LENGTH_SHORT).show() }
            }
            articlePanel.addView(card)
            articlePanel.addView(divider())
        }
    }

    private fun showAddSourceDialog() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val nameInput = EditText(this).apply { hint = "来源名称（可选，例如 BBC News）" }
        val urlInput = EditText(this).apply {
            hint = "RSS / Atom URL（https://...）"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        form.addView(nameInput)
        form.addView(urlInput)
        AlertDialog.Builder(this)
            .setTitle("添加公开信息来源")
            .setView(form)
            .setNegativeButton("取消", null)
            .setPositiveButton("添加", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val address = urlInput.text.toString().trim()
                        val parsed = try { URL(address) } catch (_: Exception) { null }
                        if (parsed == null || parsed.protocol !in listOf("http", "https") || parsed.host.isNullOrBlank()) {
                            urlInput.error = "请输入有效的 HTTP 或 HTTPS 订阅地址"
                            return@setOnClickListener
                        }
                        if (sources.any { it.url.equals(address, true) }) {
                            urlInput.error = "这个来源已经添加"
                            return@setOnClickListener
                        }
                        val label = nameInput.text.toString().trim().ifBlank { parsed.host }
                        sources.add(FeedSource(label, address))
                        saveSources()
                        renderSources()
                        updateStatus()
                        dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun refreshAll() {
        if (running) return
        if (sources.isEmpty()) {
            Toast.makeText(this, "请先添加 RSS / Atom 来源", Toast.LENGTH_SHORT).show()
            return
        }
        running = true
        completed = 0
        failed = 0
        total = sources.size
        refreshButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        updateStatus()
        val completion: CompletionService<Pair<FeedSource, Result<List<FeedItem>>>> = ExecutorCompletionService(pool)
        sources.toList().forEach { source ->
            completion.submit<Pair<FeedSource, Result<List<FeedItem>>>> {
                source to runCatching { fetchFeed(source) }
            }
        }
        pool.execute {
            repeat(total) {
                val result = try { completion.take().get() } catch (e: Exception) { null }
                main.post {
                    completed++
                    if (result == null || result.second.isFailure) {
                        failed++
                    } else {
                        result.second.getOrNull().orEmpty().forEach { item ->
                            val old = articles[item.url]
                            if (old == null || item.published > old.published) articles[item.url] = item
                        }
                        saveArticles()
                        renderArticles()
                    }
                    progress.progress = (completed * 100 / total)
                    updateStatus()
                }
            }
            main.post {
                running = false
                refreshButton.isEnabled = true
                progress.visibility = View.GONE
                status.text = "本轮完成 · ${total - failed}/$total 个来源成功 · 共 ${articles.size} 条消息"
            }
        }
    }

    private fun fetchFeed(source: FeedSource): List<FeedItem> {
        val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.40 (Android; public RSS reader)")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            connection.inputStream.use { input ->
                parser.setInput(input, null)
                val found = mutableListOf<FeedItem>()
                var inEntry = false
                var title = ""
                var link = ""
                var summary = ""
                var date = ""
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "item" || tag == "entry") {
                                inEntry = true; title = ""; link = ""; summary = ""; date = ""
                            } else if (inEntry) {
                                when (tag) {
                                    "link" -> {
                                        val href = parser.getAttributeValue(null, "href")
                                        val rel = parser.getAttributeValue(null, "rel")
                                        if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate")) link = href
                                        else if (href.isNullOrBlank()) link = parser.nextText().trim()
                                    }
                                    "title" -> title = parser.nextText().trim()
                                    "description", "summary", "content", "encoded" -> if (summary.isBlank()) summary = parser.nextText().trim()
                                    "pubdate", "published", "updated", "date" -> if (date.isBlank()) date = parser.nextText().trim()
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            if (tag == "item" || tag == "entry") {
                                val cleanLink = link.trim()
                                if (title.isNotBlank() && cleanLink.startsWith("http")) {
                                    found.add(FeedItem(title.cleanText(), cleanLink, summary.cleanText(), parseDate(date), source.name))
                                }
                                inEntry = false
                            }
                        }
                    }
                    event = parser.next()
                }
                return found
            }
        } finally { connection.disconnect() }
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm zzz",
            "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd"
        )
        for (pattern in patterns) try {
            val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = true; timeZone = TimeZone.getTimeZone("UTC") }
            val parsed = format.parse(value.trim())
            if (parsed != null) return parsed.time
        } catch (_: Exception) { }
        return 0L
    }

    private fun String.cleanText(): String =
        replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ").trim()

    private fun loadState() {
        val sourceArray = try { JSONArray(prefs.getString("sources", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until sourceArray.length()) try {
            val obj = sourceArray.getJSONObject(i)
            sources.add(FeedSource(obj.getString("name"), obj.getString("url")))
        } catch (_: Exception) { }
        val itemArray = try { JSONArray(prefs.getString("articles", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until itemArray.length()) try {
            val o = itemArray.getJSONObject(i)
            val item = FeedItem(o.getString("title"), o.getString("url"), o.optString("summary"), o.optLong("published"), o.optString("source"))
            articles[item.url] = item
        } catch (_: Exception) { }
    }

    private fun saveSources() {
        val array = JSONArray()
        sources.forEach { array.put(JSONObject().put("name", it.name).put("url", it.url)) }
        prefs.edit().putString("sources", array.toString()).apply()
    }

    private fun saveArticles() {
        val array = JSONArray()
        articles.values.sortedByDescending { it.published }.take(1000).forEach {
            array.put(JSONObject().put("title", it.title).put("url", it.url).put("summary", it.summary)
                .put("published", it.published).put("source", it.source))
        }
        prefs.edit().putString("articles", array.toString()).apply()
    }

    private fun updateStatus() {
        status.text = if (running) "正在高速刷新 · $completed/$total 个来源完成 · 失败 $failed 个"
        else "手动刷新 · 已接入 ${sources.size} 个来源 · 已保存 ${articles.size} 条消息"
    }

    private fun emptyText(value: String) = TextView(this).apply {
        text = value; textSize = 12f; setTextColor(0xFF7A8798.toInt())
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setBackgroundColor(0xFFFFFFFF.toInt())
    }
    private fun divider() = View(this).apply {
        setBackgroundColor(0xFFE7EBF0.toInt())
        layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { bottomMargin = dp(6) }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) pool.shutdownNow()
    }
}
