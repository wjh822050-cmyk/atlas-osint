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

class MainActivity : Activity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var feedContainer: LinearLayout
    private lateinit var feedStatusView: TextView
    private lateinit var feedRefreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Remove the obsolete investigation-task database left by earlier app versions.
        deleteDatabase("atlas_research.db")
        showHome()
    }

    private fun showHome() {
        setContentView(createContentView())
        renderSavedTimeline()
    }

    private fun renderSavedTimeline() {
        if (!::feedContainer.isInitialized) return
        val items = FeedRepository.readSaved(this).sortedWith(
            compareByDescending<FeedItem> { it.publishedAt > 0L }
                .thenByDescending { it.publishedAt }
        )
        feedContainer.removeAllViews()
        feedStatusView.text = if (items.isEmpty()) "暂无符合情报需求的内容" else "已保存 ${items.size} 条 · 最新发布在顶部 · 按日期分组"
        var previousDay: String? = null
        val dayFormatter = DateFormat.getDateInstance(DateFormat.MEDIUM)
        items.forEach { item ->
            val day = if (item.publishedAt > 0L) dayFormatter.format(Date(item.publishedAt)) else "时间未知"
            if (day != previousDay) {
                feedContainer.addView(TextView(this).apply {
                    text = day
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(2), dp(12), 0, dp(8))
                })
                previousDay = day
            }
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
                text = item.source
                textSize = 11f
                alpha = 0.65f
                setPadding(0, 0, 0, dp(4))
            })
            card.addView(TextView(this).apply {
                text = item.title.ifBlank { "(无标题)" }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            val date = if (item.publishedAt > 0L) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt))
            } else "时间未知"
            card.addView(TextView(this).apply {
                text = date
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
        if (!::feedRefreshButton.isInitialized) return
        feedRefreshButton.isEnabled = false
        feedStatusView.text = "正在检查公开信息来源…"
        ioExecutor.execute {
            val result = runCatching { FeedRepository.refresh(this) }
                .getOrElse { RefreshResult(false, message = it.message ?: "未知错误") }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::feedContainer.isInitialized) return@runOnUiThread
                renderSavedTimeline()
                feedStatusView.text = if (result.success) {
                    "${result.message} · 新增 ${result.added} 条 · 共 ${FeedRepository.readSaved(this).size} 条"
                } else result.message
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
            text = "NTD情报需求相关内容"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(6))
        })
        content.addView(TextView(this).apply {
            text = "中国政治、政策、军事安全、社会稳定、经济金融、外交战略、人权司法、台海安全"
            textSize = 13f
            alpha = 0.7f
            setPadding(0, 0, 0, dp(6))
        })
        feedStatusView = TextView(this).apply {
            text = "手动刷新 · 只收录符合情报需求的内容 · 最新发布在顶部"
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
