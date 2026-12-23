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
    private lateinit var randContainer: LinearLayout
    private lateinit var randStatusView: TextView
    private lateinit var randRefreshButton: Button
    private lateinit var observerContainer: LinearLayout
    private lateinit var observerStatusView: TextView
    private lateinit var observerRefreshButton: Button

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
        renderRandItems()
        renderObserverItems()
        refreshTimeline()
        refreshPresidentialFeeds()
        refreshRandFeeds()
        refreshObserverFeeds()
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

    private fun renderRandItems() {
        if (!::randContainer.isInitialized) return
        val items = RandFeedRepository.readSaved(this)
        randContainer.removeAllViews()
        randStatusView.text = if (items.isEmpty()) "暂无已保存的 RAND 公开资料" else
            "已保存 ${items.size} 条 · 英文、简体中文、阿拉伯语 · 按发布时间排序"
        items.forEach { item ->
            val card = makeCard()
            card.setOnClickListener { openLink(item.link) }
            card.addView(makeText(item.title.ifBlank { "(无标题)" }, 15f, true))
            val date = if (item.publishedAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt)) else "时间未提供"
            card.addView(makeText("${item.language} · ${item.section} · $date", 12f))
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) card.addView(makeText(summary, 14f))
            randContainer.addView(card, itemLayoutParams())
        }
    }

    private fun refreshRandFeeds() {
        if (!::randRefreshButton.isInitialized) return
        randRefreshButton.isEnabled = false
        randStatusView.text = "正在采集 RAND 英文公开出版物、评论、新闻、播客，以及中文和阿拉伯语译文目录…"
        ioExecutor.execute {
            val result = runCatching { RandFeedRepository.refresh(this) }
                .getOrElse { RandRefreshResult(false, 0, 0, 27, it.message ?: "未知错误") }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::randContainer.isInitialized) return@runOnUiThread
                renderRandItems()
                randStatusView.text = "${result.message} · 成功 ${result.sourcesSucceeded}/27 · 失败 ${result.sourcesFailed} · 新增 ${result.added} 条 · 当前 ${RandFeedRepository.readSaved(this).size} 条"
                randRefreshButton.isEnabled = true
            }
        }
    }

    private fun renderObserverItems() {
        if (!::observerContainer.isInitialized) return
        val items = ObserverFeedRepository.readSaved(this)
        observerContainer.removeAllViews()
        observerStatusView.text = if (items.isEmpty()) "暂无已保存的观察者网资料" else
            "已保存 ${items.size} 条 · 中文官网栏目与风闻 · 按发布时间排序"
        items.forEach { item ->
            val card = makeCard()
            card.setOnClickListener { openLink(item.link) }
            card.addView(makeText(item.title.ifBlank { "(无标题)" }, 15f, true))
            val date = if (item.publishedAt > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt)) else "时间未提供"
            card.addView(makeText("${item.section} · $date", 12f))
            if (item.description.isNotBlank()) card.addView(makeText(item.description, 14f))
            observerContainer.addView(card, itemLayoutParams())
        }
    }

    private fun refreshObserverFeeds() {
        if (!::observerRefreshButton.isInitialized) return
        observerRefreshButton.isEnabled = false
        observerStatusView.text = "正在采集观察者网中文公开栏目及风闻社区…"
        ioExecutor.execute {
            val result = runCatching { ObserverFeedRepository.refresh(this) }
                .getOrElse { ObserverRefreshResult(false, 0, 0, 1, it.message ?: "未知错误") }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::observerContainer.isInitialized) return@runOnUiThread
                renderObserverItems()
                observerStatusView.text = "${result.message} · 成功页面 ${result.pagesSucceeded} · 失败 ${result.pagesFailed} · 新增 ${result.added} 条 · 当前 ${ObserverFeedRepository.readSaved(this).size} 条"
                observerRefreshButton.isEnabled = true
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

        content.addView(makeText("RAND 兰德公司 · 全球公开研究", 20f, true).apply { setPadding(0, dp(28), 0, dp(6)) })
        content.addView(makeText("英文：最新出版物、研究报告、文章、评论、新闻稿、播客、活动与多媒体。中文和阿拉伯语：官方翻译出版物、专题目录、新闻及多媒体页面。", 13f))
        randStatusView = makeText("正在读取已保存的 RAND 资料…", 13f)
        content.addView(randStatusView)
        randRefreshButton = Button(this).apply {
            text = "立即更新 RAND 全部公开来源"
            setOnClickListener { refreshRandFeeds() }
        }
        content.addView(randRefreshButton)
        randContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        content.addView(randContainer)

        content.addView(makeText("观察者网 · 中文全部公开栏目", 20f, true).apply { setPadding(0, dp(28), 0, dp(6)) })
        content.addView(makeText("覆盖官网导航栏目：财经、国际、军事、出行、金融、产经、科技、城事、健康、视频，以及首页、专题、观察者头条、新知和风闻社区。保存公开标题、页面摘要及原文链接。", 13f))
        observerStatusView = makeText("正在读取已保存的观察者网资料…", 13f)
        content.addView(observerStatusView)
        observerRefreshButton = Button(this).apply {
            text = "立即更新观察者网全部公开栏目"
            setOnClickListener { refreshObserverFeeds() }
        }
        content.addView(observerRefreshButton)
        observerContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        content.addView(observerContainer)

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
