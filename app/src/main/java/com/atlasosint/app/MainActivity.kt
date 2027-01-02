package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

internal data class DataItem(
    val id: String,
    val title: String,
    val domain: String,
    val source: String,
    val url: String,
    val observedAt: Long,
    val detail: String,
    val quality: String
)

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("reader", MODE_PRIVATE) }
    private val items = LinkedHashMap<String, DataItem>()
    private lateinit var status: TextView
    private lateinit var refreshButton: Button
    private lateinit var timeline: LinearLayout
    private var refreshing = false
    private var autoRefreshEnabled = true

    private val refreshIntervalMs = 30L * 60L * 1000L
    private val autoRefreshTask = object : Runnable {
        override fun run() {
            if (autoRefreshEnabled && !isFinishing) {
                refreshNews()
                ui.postDelayed(this, refreshIntervalMs)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        autoRefreshEnabled = prefs.getBoolean("auto_refresh", true)
        loadSaved()
        buildReader()
        renderTimeline()
        refreshNews()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun makeText(
        value: String,
        size: Float = 14f,
        bold: Boolean = false,
        color: Int = 0xFF243447.toInt()
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
        setPadding(dp(4), dp(5), dp(4), dp(5))
    }

    private fun buildReader() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            setBackgroundColor(0xFFF3F6F9.toInt())
        }

        page.addView(makeText("ATLAS 阅读器", 23f, true))
        page.addView(makeText("新闻时间线", 13f, false, 0xFF738195.toInt()))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshNews() }
        }

        val autoSwitch = Switch(this).apply {
            text = "自动刷新"
            isChecked = autoRefreshEnabled
            setOnCheckedChangeListener { _, enabled ->
                autoRefreshEnabled = enabled
                prefs.edit().putBoolean("auto_refresh", enabled).apply()
                ui.removeCallbacks(autoRefreshTask)
                if (enabled) ui.postDelayed(autoRefreshTask, refreshIntervalMs)
            }
        }

        controls.addView(refreshButton)
        controls.addView(autoSwitch)
        page.addView(controls)

        status = makeText("正在读取本地文章…", 12f, false, 0xFF66758A.toInt())
        page.addView(status)

        timeline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this)
        scroll.addView(timeline)
        page.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(page)
    }

    private fun refreshNews() {
        if (refreshing || isFinishing) return
        refreshing = true
        refreshButton.isEnabled = false
        refreshButton.text = "刷新中…"
        status.text = "正在更新新闻；已有文章会保留。"

        worker.execute {
            try {
                val result = NewsFeedCollector.collect { batch, completed, total, found, failed ->
                    if (batch.isNotEmpty()) {
                        synchronized(items) {
                            batch.forEach { incoming ->
                                val old = items[incoming.id]
                                items[incoming.id] = if (old == null) incoming else
                                    old.copy(
                                        source = (old.source.split(" · ") + incoming.source.split(" · "))
                                            .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                    )
                            }
                            trimAndSave()
                        }
                    }
                    ui.post {
                        if (!isFinishing) {
                            status.text = "来源刷新 " + completed + "/" + total +
                                " · 已发现 " + found + " 篇 · 暂不可用 " + failed + " 个来源"
                            if (completed % 4 == 0 || completed == total) renderTimeline()
                        }
                    }
                }

                synchronized(items) {
                    result.items.forEach { incoming ->
                        val old = items[incoming.id]
                        items[incoming.id] = if (old == null) incoming else
                            old.copy(
                                source = (old.source.split(" · ") + incoming.source.split(" · "))
                                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                            )
                    }
                    trimAndSave()
                }

                ui.post {
                    if (!isFinishing) {
                        refreshing = false
                        refreshButton.isEnabled = true
                        refreshButton.text = "手动刷新"
                        status.text = "刷新完成 · 成功 " + result.successfulFeeds +
                            " 个来源 · 失败 " + result.failedFeeds +
                            " 个来源 · 时间线共 " + synchronized(items) { items.size } + " 篇"
                        renderTimeline()
                    }
                }
            } catch (error: Exception) {
                ui.post {
                    if (!isFinishing) {
                        refreshing = false
                        refreshButton.isEnabled = true
                        refreshButton.text = "手动刷新"
                        status.text = "刷新失败：" + (error.message ?: "网络或解析错误") +
                            "；本地已保存文章仍可阅读。"
                    }
                }
            }
        }
    }

    private fun renderTimeline() {
        if (!::timeline.isInitialized) return
        val snapshot = synchronized(items) {
            items.values.sortedByDescending { it.observedAt }.take(250)
        }
        timeline.removeAllViews()

        if (snapshot.isEmpty()) {
            timeline.addView(makeText("暂无文章。点击“手动刷新”获取新闻。", 14f))
            return
        }

        snapshot.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(8))
                setBackgroundColor(0xFFFFFFFF.toInt())
                isClickable = true
                isFocusable = true
                setOnClickListener { showArticle(item) }
            }
            card.addView(makeText(item.title, 15f, true))
            card.addView(makeText(item.domain, 11f, true, 0xFF66758A.toInt()))
            card.addView(makeText(item.source, 11f, false, 0xFF356B91.toInt()))
            val time = if (item.observedAt > 0L) formatTime(item.observedAt) else "发布时间未提供"
            card.addView(makeText(time, 11f, false, 0xFF738195.toInt()))
            if (item.detail.isNotBlank()) {
                card.addView(makeText(item.detail, 12f, false, 0xFF536477.toInt()))
            }
            timeline.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
        }
    }

    private fun showArticle(item: DataItem) {
        val message = item.source + "\n" +
            (if (item.observedAt > 0L) formatTime(item.observedAt) else "发布时间未提供") +
            "\n\n" + item.detail
        AlertDialog.Builder(this)
            .setTitle(item.title)
            .setMessage(message)
            .setNegativeButton("关闭", null)
            .setPositiveButton("打开原文") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                } catch (_: Exception) {
                    status.text = "无法打开原文链接"
                }
            }
            .show()
    }

    private fun loadSaved() {
        val saved = prefs.getString("items", null) ?: return
        try {
            val array = JSONArray(saved)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val item = DataItem(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    domain = obj.optString("domain", "新闻资讯"),
                    source = obj.optString("source"),
                    url = obj.optString("url"),
                    observedAt = obj.optLong("observedAt"),
                    detail = obj.optString("detail"),
                    quality = obj.optString("quality")
                )
                if (item.id.isNotBlank() && item.title.isNotBlank()) items[item.id] = item
            }
        } catch (_: Exception) {
            items.clear()
        }
    }

    private fun trimAndSave() {
        val sorted = items.values.sortedByDescending { it.observedAt }.take(500)
        items.clear()
        sorted.forEach { items[it.id] = it }
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("domain", item.domain)
                put("source", item.source)
                put("url", item.url)
                put("observedAt", item.observedAt)
                put("detail", item.detail)
                put("quality", item.quality)
            })
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    private fun formatTime(timestamp: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(autoRefreshTask)
        if (autoRefreshEnabled) ui.postDelayed(autoRefreshTask, refreshIntervalMs)
    }

    override fun onPause() {
        ui.removeCallbacks(autoRefreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }
}
