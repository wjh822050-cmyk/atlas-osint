package com.atlasosint.app

import android.app.Activity
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var feedContainer: LinearLayout
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheduleBackgroundRefresh()
        setContentView(createScreen())
        renderSavedFeed()
        refreshFeed()
    }

    override fun onResume() {
        super.onResume()
        if (::feedContainer.isInitialized) renderSavedFeed()
    }

    private fun createScreen(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(24))
        }
        content.addView(TextView(this).apply {
            text = "ATLAS OSINT"; textSize = 26f; setTypeface(null, Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "X 公开时间线 · @sentdefender"; textSize = 16f
            setPadding(0, dp(8), 0, dp(12))
        })
        statusView = TextView(this).apply { text = "正在读取订阅内容…"; textSize = 13f; alpha = 0.7f }
        content.addView(statusView)
        content.addView(Button(this).apply {
            text = "立即更新"; setOnClickListener { refreshFeed() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10); bottomMargin = dp(14)
        })
        content.addView(TextView(this).apply {
            text = "访客公开内容；来源可见范围有限。后台更新由 Android 系统调度。"
            textSize = 12f; alpha = 0.6f; setPadding(0, 0, 0, dp(16))
        })
        feedContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(feedContainer)
        return ScrollView(this).apply { isFillViewport = true; addView(content) }
    }

    private fun renderSavedFeed() {
        val items = FeedRepository.readSaved(this)
        feedContainer.removeAllViews()
        statusView.text = if (items.isEmpty()) "尚无已保存内容。正在尝试连接公开订阅源。"
            else "已保存 ${items.size} 条 · 按发布时间从新到旧"
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                setBackgroundColor(0xFFF2F4F7.toInt())
                isClickable = true; isFocusable = true
                setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) } }
            }
            card.addView(TextView(this).apply {
                text = item.title.ifBlank { "(无标题)" }; textSize = 16f; setTypeface(null, Typeface.BOLD)
            })
            val dateText = if (item.publishedAt > 0L)
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(item.publishedAt))
            else "时间未知"
            card.addView(TextView(this).apply {
                text = "@sentdefender  ·  $dateText"; textSize = 12f; alpha = 0.65f
                setPadding(0, dp(7), 0, dp(7))
            })
            val summary = android.text.Html.fromHtml(item.description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (summary.isNotBlank()) card.addView(TextView(this).apply { text = summary; textSize = 14f; maxLines = 8 })
            feedContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun refreshFeed() {
        statusView.text = "正在更新公开时间线…"
        Thread {
            val result = FeedRepository.refresh(this)
            runOnUiThread {
                renderSavedFeed()
                statusView.text = if (result.success)
                    "更新完成 · 新增 ${result.added} 条 · 共 ${FeedRepository.readSaved(this).size} 条"
                else "更新失败：${result.message}。保留本地已有内容，可稍后重试。"
            }
        }.start()
    }

    private fun scheduleBackgroundRefresh() {
        val scheduler = getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val job = JobInfo.Builder(FeedRefreshJobService.JOB_ID, ComponentName(this, FeedRefreshJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(15 * 60 * 1000L)
            .build()
        scheduler.schedule(job)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
