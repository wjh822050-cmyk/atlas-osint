package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var autoRefresh: Switch
    private lateinit var timeline: LinearLayout

    private val refreshIntervalMs = 5 * 60 * 1000L
    private val refreshTask = object : Runnable {
        override fun run() {
            if (autoRefresh.isChecked) {
                refreshTimeline()
                handler.postDelayed(this, refreshIntervalMs)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 12)
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val manualRefresh = Button(this).apply {
            text = "手动刷新"
            setOnClickListener { refreshTimeline() }
        }

        autoRefresh = Switch(this).apply {
            text = "自动刷新"
            isChecked = false
            setOnCheckedChangeListener { _, enabled ->
                handler.removeCallbacks(refreshTask)
                if (enabled) handler.postDelayed(refreshTask, refreshIntervalMs)
            }
        }

        controls.addView(manualRefresh)
        controls.addView(autoRefresh)
        root.addView(controls)

        status = TextView(this).apply {
            text = "时间线已就绪"
            textSize = 13f
            setPadding(4, 12, 4, 12)
        }
        root.addView(status)

        val timelineTitle = TextView(this).apply {
            text = "时间线"
            textSize = 20f
            setPadding(4, 12, 4, 12)
        }
        root.addView(timelineTitle)

        val scroll = ScrollView(this)
        timeline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        timeline.addView(TextView(this).apply {
            text = "暂无时间线内容"
            textSize = 15f
            setPadding(8, 20, 8, 20)
        })
        scroll.addView(timeline)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
    }

    private fun refreshTimeline() {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        status.text = "最近刷新：$time；当前未配置数据接入"
    }

    override fun onResume() {
        super.onResume()
        if (::autoRefresh.isInitialized && autoRefresh.isChecked) {
            handler.removeCallbacks(refreshTask)
            handler.postDelayed(refreshTask, refreshIntervalMs)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
