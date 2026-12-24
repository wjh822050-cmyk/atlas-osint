package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val collector = MofcomCollector()
    private lateinit var timeline: LinearLayout
    private lateinit var status: TextView
    private lateinit var refreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 23f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "中国商务部公开信息 · 官方网站直接采集 · 按时间排序 · 手动刷新"
            textSize = 14f
            setPadding(0, dp(3), 0, dp(8))
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = "商务部全站公开来源"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        refreshButton = Button(this).apply {
            text = "刷新"
            setOnClickListener { loadMofcom() }
        }
        row.addView(refreshButton)
        root.addView(row)
        status = TextView(this).apply {
            text = "已配置商务部政务公开、开放数据平台、商务数据中心及官方直属站点"
            textSize = 12f
            alpha = 0.72f
            setPadding(0, dp(2), 0, dp(8))
        }
        root.addView(status)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(timeline)
        root.addView(scroll)
        setContentView(root)
        addMessage("点击刷新，直接采集商务部官方公开栏目、开放数据目录、商务统计页面及可发现的官方文章链接。")
    }

    private fun loadMofcom() {
        refreshButton.isEnabled = false
        status.text = "正在扫描商务部官方公开站点与数据目录…"
        executor.execute {
            try {
                val result = collector.collect()
                runOnUiThread {
                    render(result.items)
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    status.text = "扫描完成 · " + result.visitedPages + " 个页面 · " +
                        result.items.size + " 条内容/数据记录 · " + result.failedPages +
                        " 个页面失败 · " + time
                    refreshButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "采集失败：" + (error.message ?: "网络或来源暂不可用")
                    refreshButton.isEnabled = true
                }
            }
        }
    }

    private fun render(items: List<MofcomItem>) {
        timeline.removeAllViews()
        if (items.isEmpty()) {
            addMessage("本次没有提取到可展示内容。失败页面和空结果不会伪装成采集成功。")
            return
        }
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(10), dp(2), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) }
            }
            card.addView(TextView(this).apply {
                text = if (item.publishedAt > 0)
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(item.publishedAt))
                else "发布时间未识别"
                textSize = 11f
                alpha = 0.65f
            })
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, dp(4), 0, dp(3))
            })
            if (item.summary.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = if (android.os.Build.VERSION.SDK_INT >= 24)
                        Html.fromHtml(item.summary, Html.FROM_HTML_MODE_COMPACT)
                    else {
                        @Suppress("DEPRECATION")
                        Html.fromHtml(item.summary)
                    }
                    textSize = 13f
                    alpha = 0.82f
                    maxLines = 5
                })
            }
            card.addView(TextView(this).apply {
                text = item.source + " · 打开官方原文/数据页"
                textSize = 11f
                alpha = 0.65f
                setPadding(0, dp(5), 0, 0)
            })
            timeline.addView(card)
            timeline.addView(View(this).apply {
                setBackgroundColor(0x22000000)
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            })
        }
    }

    private fun addMessage(message: String) {
        timeline.removeAllViews()
        timeline.addView(TextView(this).apply {
            text = message
            textSize = 14f
            setPadding(0, dp(20), 0, dp(20))
        })
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
