package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class MainActivity : Activity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var feedContainer: LinearLayout
    private lateinit var feedStatusView: TextView
    private lateinit var feedRefreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FeedRepository.clearLegacyXData(this)
        showHome()
    }

    private fun showHome() {
        setContentView(createContentView())
        renderSavedTimeline()
    }

    private fun renderSavedTimeline() {
        if (!::feedContainer.isInitialized) return
        val items = FeedRepository.readSaved(this)
        feedContainer.removeAllViews()
        feedStatusView.text = if (items.isEmpty()) "暂无已保存内容 · 点击手动刷新" else "本地已有 ${items.size} 条内容 · 按发布时间排序"
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = roundedBackground(0xFFF2F4F7.toInt())
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (item.link.isNotBlank()) {
                        runCatching {
                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(item.link)))
                        }
                    }
                }
            }
            card.addView(TextView(this).apply {
                text = item.title.ifBlank { "(无标题)" }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            val date = if (item.publishedAt > 0L) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt))
            } else "时间未知"
            card.addView(TextView(this).apply {
                text = "${item.account} · $date"
                textSize = 12f
                alpha = 0.7f
                setPadding(0, dp(6), 0, dp(6))
            })
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) {
                card.addView(TextView(this).apply { text = summary; textSize = 14f; maxLines = 6 })
            }
            feedContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
    }

    private fun refreshTimeline() {
        if (!::feedRefreshButton.isInitialized || !feedRefreshButton.isEnabled) return
        feedRefreshButton.isEnabled = false
        feedStatusView.text = "正在手动刷新 NTD 相关公开内容…"
        ioExecutor.execute {
            val result = runCatching { FeedRepository.refresh(applicationContext) }
                .getOrElse {
                    val message = if (it is TimeoutException) "采集超时，请检查网络后重试" else (it.message ?: "未知错误")
                    RefreshResult(false, message = message)
                }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::feedContainer.isInitialized) return@runOnUiThread
                renderSavedTimeline()
                val total = FeedRepository.readSaved(this).size
                feedStatusView.text = if (result.success) {
                    "刷新完成 · 新增 ${result.added} 条 · 共 $total 条"
                } else {
                    "刷新未完成 · ${result.message}"
                }
                feedRefreshButton.isEnabled = true
            }
        }
    }

    private fun createContentView(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }
        content.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "公开信息时间线"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(6))
        })
        content.addView(TextView(this).apply {
            text = "NTD 情报需求相关内容"
            textSize = 13f
            alpha = 0.7f
            setPadding(0, 0, 0, dp(6))
        })
        feedStatusView = TextView(this).apply {
            text = "正在读取本地内容…"
            textSize = 13f
            setPadding(0, 0, 0, dp(8))
        }
        content.addView(feedStatusView)
        feedRefreshButton = Button(this).apply {
            text = "手动刷新"
            setOnClickListener { refreshTimeline() }
        }
        content.addView(feedRefreshButton)
        feedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        content.addView(feedContainer)
        return ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
    }

    private fun roundedBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        ioExecutor.shutdown()
        super.onDestroy()
    }
}
