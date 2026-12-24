package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.HashSet

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var cursor = ""
    private var total = 0
    private var loading = false
    private val articleIds = HashSet<String>()
    private var refreshPolling = false
    private lateinit var statusView: TextView
    private lateinit var list: LinearLayout
    private lateinit var moreButton: Button

    private val autoRefresh = object : Runnable {
        override fun run() {
            loadPage(reset = true)
            handler.postDelayed(this, 60_000)
        }
    }

    private val cloudBaseUrl: String by lazy {
        val info = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        info.metaData?.getString("com.atlasosint.app.CLOUD_API_BASE_URL")?.trim()?.trimEnd('/') ?: ""
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildTimeline()
        if (cloudBaseUrl.isBlank()) {
            statusView.text = "云端服务尚未配置：部署服务器后填写 HTTPS API 地址"
        } else {
            loadPage(reset = true)
        }
    }

    override fun onStart() {
        super.onStart()
        if (cloudBaseUrl.isNotBlank()) handler.postDelayed(autoRefresh, 60_000)
    }

    override fun onStop() {
        handler.removeCallbacks(autoRefresh)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun buildTimeline() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(12))
        }
        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "全球公开信息时间线"
            textSize = 15f
            setPadding(0, dp(4), 0, dp(10))
        })
        statusView = TextView(this).apply {
            text = "正在连接云端…"
            textSize = 12f
            alpha = 0.75f
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(statusView)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "刷新"
            setOnClickListener { refreshAll() }
        })
        moreButton = Button(this).apply {
            text = "加载更早信息"
            visibility = View.GONE
            setOnClickListener { loadPage(reset = false) }
        }
        actions.addView(moreButton)
        root.addView(actions)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun loadPage(reset: Boolean) {
        if (loading) return
        if (cloudBaseUrl.isBlank()) {
            statusView.text = "云端服务尚未配置：等待 HTTPS API 地址"
            return
        }
        if (!cloudBaseUrl.startsWith("https://", ignoreCase = true)) {
            statusView.text = "连接已阻止：云端 API 必须使用 HTTPS"
            return
        }
        loading = true
        statusView.text = "正在同步公开信息…"
        val pageCursor = if (reset) "" else cursor
        worker.execute {
            try {
                val status = getJson("/api/v1/status")
                val pagePath = if (pageCursor.isBlank()) "/api/v1/articles?limit=50" else "/api/v1/articles?limit=50&cursor=${URLEncoder.encode(pageCursor, "UTF-8")}"
                val page = getJson(pagePath)
                val items = page.optJSONArray("items")
                runOnUiThread {
                    if (reset) {
                        list.removeAllViews()
                        articleIds.clear()
                        cursor = ""
                    }
                    if (items != null) {
                        for (i in 0 until items.length()) {
                            val item = items.optJSONObject(i) ?: continue
                            addArticle(item, prepend = false)
                        }
                    }
                    val count = page.optInt("count", 0)
                    cursor = page.optString("next_cursor", "")
                    total = page.optInt("total", total)
                    val sources = status.optInt("sources", 0)
                    val articles = status.optInt("articles", total)
                    statusView.text = if (status.optBoolean("refresh_running", false)) {
                        "后台增量采集中 · $sources 个来源 · $articles 条公开信息"
                    } else {
                        "云端运行中 · $sources 个来源 · $articles 条公开信息"
                    }
                    moreButton.visibility = if (page.optBoolean("has_more", false)) View.VISIBLE else View.GONE
                    loading = false
                }
            } catch (error: Exception) {
                runOnUiThread {
                    statusView.text = "云端同步失败：${error.message ?: "连接错误"}"
                    loading = false
                }
            }
        }
    }

    private fun refreshAll() {
        if (cloudBaseUrl.isBlank() || !cloudBaseUrl.startsWith("https://", ignoreCase = true)) {
            loadPage(reset = true)
            return
        }
        if (loading) return
        loading = true
        statusView.text = "正在启动后台增量采集…"
        worker.execute {
            try {
                val connection = URL("$cloudBaseUrl/api/v1/refresh").openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = 8_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", "application/json")
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) throw IOException("HTTP $code")
                } finally {
                    connection.disconnect()
                }
                runOnUiThread {
                    loading = false
                    statusView.text = "已启动并行刷新，正在获取首批新信息…"
                    beginRefreshPolling()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    loading = false
                    statusView.text = "启动采集失败：${error.message ?: "连接错误"}"
                }
            }
        }
    }
    private fun beginRefreshPolling() {
        if (refreshPolling) return
        refreshPolling = true
        handler.postDelayed(refreshPoll, 350)
    }

    private val refreshPoll: Runnable = object : Runnable {
        override fun run() {
            if (!refreshPolling || cloudBaseUrl.isBlank()) return
            worker.execute {
                try {
                    val progress = getJson("/api/v1/refresh/progress")
                    val page = getJson("/api/v1/articles?limit=100")
                    val items = page.optJSONArray("items")
                    runOnUiThread {
                        if (items != null) {
                            for (i in items.length() - 1 downTo 0) {
                                val item = items.optJSONObject(i) ?: continue
                                addArticle(item, prepend = true)
                            }
                        }
                        val done = progress.optInt("completed", 0)
                        val totalSources = progress.optInt("total", 0)
                        val succeeded = progress.optInt("succeeded", 0)
                        val failed = progress.optInt("failed", 0)
                        val pending = (totalSources - done).coerceAtLeast(0)
                        val added = progress.optInt("new_articles", 0)
                        val current = progress.optString("current_source", "")
                        statusView.text = if (progress.optBoolean("running", false)) {
                            "正在高速并行采集 · $done/$totalSources 个来源完成 · 新增 $added 条 · 失败 $failed · 待处理 $pending" +
                                if (current.isNotBlank()) "\n当前来源：$current" else ""
                        } else {
                            refreshPolling = false
                            "刷新完成 · 成功 $succeeded 个来源 · 失败 $failed 个来源 · 新增 $added 条；未更新的旧信息继续保留"
                        }
                        if (refreshPolling) handler.postDelayed(refreshPoll, 700)
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        statusView.text = "采集继续进行中，进度暂时无法读取：${error.message ?: "连接错误"}"
                        handler.postDelayed(refreshPoll, 1_500)
                    }
                }
            }
        }
    }
    private fun getJson(path: String): JSONObject {
        val connection = URL(cloudBaseUrl + path).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun addArticle(item: JSONObject, prepend: Boolean = false) {
        val articleId = item.optString("id").ifBlank { item.optString("url") }
        if (articleId.isNotBlank() && !articleIds.add(articleId)) return
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundResource(android.R.drawable.dialog_holo_light_frame)
        }
        card.addView(TextView(this).apply {
            text = item.optString("title", "未命名公开信息")
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        })
        val metadata = listOf(
            item.optString("platform"),
            item.optString("resource_type"),
            item.optString("published")
        ).filter { it.isNotBlank() }
        if (metadata.isNotEmpty()) card.addView(TextView(this).apply {
            text = metadata.joinToString(" · ")
            textSize = 11f
            alpha = 0.65f
            setPadding(0, dp(4), 0, dp(4))
        })
        val summary = item.optString("summary").ifBlank { item.optString("body") }
        if (summary.isNotBlank()) card.addView(TextView(this).apply {
            text = summary.take(500)
            textSize = 13f
            setPadding(0, dp(5), 0, dp(5))
        })
        val source = item.optString("source")
        if (source.isNotBlank()) card.addView(TextView(this).apply {
            text = source
            textSize = 10f
            alpha = 0.55f
        })
        val target = item.optString("url")
        if (target.startsWith("https://") || target.startsWith("http://")) {
            card.setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
            }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
        if (prepend) list.addView(card, 0, params) else list.addView(card, params)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
