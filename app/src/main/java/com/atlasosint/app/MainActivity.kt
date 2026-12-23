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
    private lateinit var presidentialContainer: LinearLayout
    private lateinit var presidentialStatusView: TextView
    private lateinit var presidentialRefreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deleteDatabase("atlas_research.db")
        showHome()
    }

    private fun showHome() {
        setContentView(createContentView())
        scheduleTimelineRefresh()
        renderSavedTimeline()
        renderPresidentialItems()
        refreshTimeline()
        refreshPresidentialFeeds()
    }

    private fun renderSavedTimeline() {
        if (!::feedContainer.isInitialized) return
        val items = FeedRepository.readSaved(this)
        feedContainer.removeAllViews()
        feedStatusView.text = if (items.isEmpty()) "暂无已保存帖子" else "已保存 ${items.size} 条 · 按发布时间排序"
        items.forEach { item ->
            val card = makeCard()
            card.setOnClickListener { openLink(item.link) }
            card.addView(makeText(item.title.ifBlank { "(无标题)" }, 15f, true))
            val date = if (item.publishedAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt)) else "时间未知"
            card.addView(makeText("@${item.account} · $date", 12f))
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) card.addView(makeText(summary, 14f))
            feedContainer.addView(card, itemLayoutParams())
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

    private fun renderPresidentialItems() {
        if (!::presidentialContainer.isInitialized) return
        val items = PresidentialFeedRepository.readSaved(this)
        presidentialContainer.removeAllViews()
        presidentialStatusView.text = if (items.isEmpty()) "暂无已保存的总统府资料" else
            "已保存 ${items.size} 条 · 乌克兰语与英语 · 按发布时间排序"
        items.forEach { item ->
            val card = makeCard()
            card.setOnClickListener { openLink(item.link) }
            card.addView(makeText(item.title.ifBlank { "(无标题)" }, 15f, true))
            val date = if (item.publishedAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt)) else "时间未知"
            card.addView(makeText("${item.language} · ${item.section} · $date", 12f))
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) card.addView(makeText(summary, 14f))
            presidentialContainer.addView(card, itemLayoutParams())
        }
    }

    private fun refreshPresidentialFeeds() {
        if (!::presidentialRefreshButton.isInitialized) return
        presidentialRefreshButton.isEnabled = false
        presidentialStatusView.text = "正在采集乌克兰总统府官方订阅源（乌克兰语、英语）…"
        ioExecutor.execute {
            val result = runCatching { PresidentialFeedRepository.refresh(this) }
                .getOrElse {
                    PresidentialRefreshResult(false, 0, 0, 18, it.message ?: "未知错误")
                }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::presidentialContainer.isInitialized) return@runOnUiThread
                renderPresidentialItems()
                presidentialStatusView.text = "${result.message} · 成功 ${result.feedsSucceeded}/18 · 新增 ${result.added} 条 · 当前 ${PresidentialFeedRepository.readSaved(this).size} 条"
                presidentialRefreshButton.isEnabled = true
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
        content.addView(makeText("ATLAS OSINT", 26f, true))
        content.addView(makeText("X 公开时间线", 20f, true).apply { setPadding(0, dp(24), 0, dp(6)) })
        content.addView(makeText("@sentdefender · @Osinttechnical", 13f).apply { alpha = 0.7f })
        feedStatusView = makeText("正在读取已保存的订阅内容…", 13f)
        content.addView(feedStatusView)
        feedRefreshButton = Button(this).apply {
            text = "立即更新 X 时间线"
            setOnClickListener { refreshTimeline() }
        }
        content.addView(feedRefreshButton)
        feedContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        content.addView(feedContainer)

        content.addView(makeText("乌克兰总统府 · 官方信息", 20f, true).apply { setPadding(0, dp(28), 0, dp(6)) })
        content.addView(makeText("覆盖官网当前提供的全部两种语言：乌克兰语、英语。采集新闻、总统府动态、讲话、文件、视频及图片库。", 13f))
        presidentialStatusView = makeText("正在读取已保存的总统府资料…", 13f)
        content.addView(presidentialStatusView)
        presidentialRefreshButton = Button(this).apply {
            text = "立即更新总统府全部订阅源"
            setOnClickListener { refreshPresidentialFeeds() }
        }
        content.addView(presidentialRefreshButton)
        presidentialContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        content.addView(presidentialContainer)

        return ScrollView(this).apply { isFillViewport = true; addView(content) }
    }

    private fun makeCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = roundedBackground(0xFFF2F4F7.toInt())
        isClickable = true
        isFocusable = true
    }

    private fun makeText(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        if (bold) setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun itemLayoutParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(8) }

    private fun openLink(link: String) {
        if (link.isNotBlank()) runCatching {
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)))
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
