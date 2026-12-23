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

private data class TimelineEntry(
    val id: String,
    val title: String,
    val source: String,
    val description: String,
    val link: String,
    val publishedAt: Long
)

class MainActivity : Activity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var timelineContainer: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var refreshButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun showHome() {
        setContentView(createContentView())
        scheduleTimelineRefresh()
        renderTimeline()
        refreshAllSources()
    }

    private fun readUnifiedTimeline(): List<TimelineEntry> {
        val entries = mutableListOf<TimelineEntry>()
        FeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "@${item.account}", item.description, item.link, item.publishedAt)
        }
        PresidentialFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "乌克兰总统府 · ${item.language} · ${item.section}", item.description, item.link, item.publishedAt)
        }
        RandFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "RAND · ${item.language} · ${item.section}", item.description, item.link, item.publishedAt)
        }
        ObserverFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "观察者网 · ${item.section}", item.description, item.link, item.publishedAt)
        }
        IswFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "ISW · ${item.section}", item.description, item.link, item.publishedAt)
        }
        NtdFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "NTD · ${item.language} · ${item.section}", item.description, item.link, item.publishedAt)
        }
        ReutersFeedRepository.readSaved(this).forEach { item ->
            entries += TimelineEntry(item.id, item.title, "Reuters · ${item.edition}检索 · ${item.section}", item.description, item.link, item.publishedAt)
        }
        return entries
            .distinctBy { it.link.ifBlank { "${it.source}:${it.id}" } }
            .sortedWith(compareByDescending<TimelineEntry> { it.publishedAt > 0L }.thenByDescending { it.publishedAt })
    }

    private fun renderTimeline() {
        if (!::timelineContainer.isInitialized) return
        val entries = readUnifiedTimeline()
        timelineContainer.removeAllViews()
        entries.forEach { item ->
            val card = makeCard()
            card.setOnClickListener { openLink(item.link) }
            card.addView(makeText(item.title.ifBlank { "(无标题)" }, 16f, true))
            val date = if (item.publishedAt > 0L) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt))
            } else "时间未提供"
            card.addView(makeText("${item.source} · $date", 12f))
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) card.addView(makeText(summary, 14f))
            timelineContainer.addView(card, itemLayoutParams())
        }
        statusView.text = if (entries.isEmpty()) "正在加载公开信息…" else "共 ${entries.size} 条 · 所有来源合并 · 按时间倒序"
    }

    private fun refreshAllSources() {
        if (!::refreshButton.isInitialized || !refreshButton.isEnabled) return
        refreshButton.isEnabled = false
        statusView.text = "正在更新全部公开信息源…"
        ioExecutor.execute {
            val results = mutableListOf<String>()
            runCatching { FeedRepository.refresh(this) }
                .onSuccess { results += "X：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "X：${it.message ?: "更新失败"}" }
            runCatching { PresidentialFeedRepository.refresh(this) }
                .onSuccess { results += "乌克兰总统府：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "乌克兰总统府：${it.message ?: "更新失败"}" }
            runCatching { RandFeedRepository.refresh(this) }
                .onSuccess { results += "RAND：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "RAND：${it.message ?: "更新失败"}" }
            runCatching { ObserverFeedRepository.refresh(this) }
                .onSuccess { results += "观察者网：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "观察者网：${it.message ?: "更新失败"}" }
            runCatching { IswFeedRepository.refresh(this) }
                .onSuccess { results += "ISW：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "ISW：${it.message ?: "更新失败"}" }
            runCatching { NtdFeedRepository.refresh(this) }
                .onSuccess { results += "新唐人电视台：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "新唐人电视台：${it.message ?: "更新失败"}" }
            runCatching { ReutersFeedRepository.refresh(this) }
                .onSuccess { results += "路透社：${it.message}（新增 ${it.added}）" }
                .onFailure { results += "路透社：${it.message ?: "更新失败"}" }
            runOnUiThread {
                if (isFinishing || isDestroyed || !::timelineContainer.isInitialized) return@runOnUiThread
                renderTimeline()
                statusView.text = results.joinToString("\n") + "\n当前共 ${readUnifiedTimeline().size} 条，按发布时间倒序排列"
                refreshButton.isEnabled = true
            }
        }
    }

    private fun scheduleTimelineRefresh() {
        val scheduler = getSystemService(android.content.Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler
        FeedRefreshJobService.SOURCE_IDS.forEach { sourceId ->
            val extras = android.os.PersistableBundle().apply {
                putInt(FeedRefreshJobService.EXTRA_SOURCE_ID, sourceId)
            }
            val job = android.app.job.JobInfo.Builder(
                FeedRefreshJobService.JOB_ID_BASE + sourceId,
                android.content.ComponentName(this, FeedRefreshJobService::class.java)
            ).setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setExtras(extras)
                .setBackoffCriteria(30_000L, android.app.job.JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPeriodic(15 * 60 * 1000L)
                .build()
            scheduler.schedule(job)
        }
    }

    private fun createContentView(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(20))
        }
        content.addView(makeText("ATLAS OSINT", 23f, true))
        content.addView(makeText("全球公开信息时间线", 14f).apply { alpha = 0.75f })
        statusView = makeText("正在读取本地资料…", 12f)
        content.addView(statusView)
        refreshButton = Button(this).apply {
            text = "刷新全部来源"
            setOnClickListener { refreshAllSources() }
        }
        content.addView(refreshButton)
        timelineContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        content.addView(timelineContainer)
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