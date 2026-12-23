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
        scheduleTimelineRefresh()
        renderSavedTimeline()
        refreshTimeline()
    }

    private fun renderSavedTimeline() {
        if (!::feedContainer.isInitialized) return
        val items = FeedRepository.readSaved(this).sortedWith(
            compareByDescending<FeedItem> { it.publishedAt > 0L }
                .thenByDescending { it.publishedAt }
        )
        feedContainer.removeAllViews()
        feedStatusView.text = if (items.isEmpty()) "暂无已保存帖子" else "已保存 ${items.size} 条 · 最新发布在顶部 · 按日期分组"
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
                text = item.title.ifBlank { "(无标题)" }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            val date = if (item.publishedAt > 0L) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt))
            } else "时间未知"
            card.addView(TextView(this).apply {
                text = "@${item.account} · $date"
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
        feedStatusView.text = "正在更新两个 X 账号…"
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

    private fun scheduleTimelineRefresh() {
        val scheduler = getSystemService(android.content.Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler
        val job = android.app.job.JobInfo.Builder(
            FeedRefreshJobService.JOB_ID,
            android.content.ComponentName(this, FeedRefreshJobService::class.java)
        ).setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(15 * 60 * 1000L)
            .build()
        scheduler.schedule(job)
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
            text = "X 公开时间线 · 按时间排序"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(6))
        })
        content.addView(TextView(this).apply {
            text = "@sentdefender · @Osinttechnical"
            textSize = 13f
            alpha = 0.7f
            setPadding(0, 0, 0, dp(6))
        })
        feedStatusView = TextView(this).apply {
            text = "最新发布在顶部，同一天的内容连续排列"
            textSize = 13f
            setPadding(0, 0, 0, dp(8))
        }
        content.addView(feedStatusView)
        feedRefreshButton = Button(this).apply {
            text = "立即更新时间线"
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
