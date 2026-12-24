package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * ATLAS OSINT base shell.
 *
 * Source adapters and collection features are intentionally not connected here.
 * The app starts with an empty source registry; later framework work can add
 * source management and pluggable collectors without hard-coding providers.
 */
class MainActivity : Activity() {
    private lateinit var sourceCount: TextView
    private lateinit var status: TextView
    private lateinit var refreshButton: Button
    private lateinit var timeline: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(8))
        }

        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 24f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "公开信息采集平台"
            textSize = 14f
            alpha = 0.72f
            setPadding(0, dp(3), 0, dp(14))
        })

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sourceCount = TextView(this).apply {
            text = "来源：0"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        toolbar.addView(sourceCount)

        refreshButton = Button(this).apply {
            text = "刷新"
            setOnClickListener {
                status.text = "当前为空壳版本：尚未配置公开信息来源。"
            }
        }
        toolbar.addView(refreshButton)
        root.addView(toolbar)

        status = TextView(this).apply {
            text = "基础框架已就绪 · 等待接入通用来源管理与采集引擎"
            textSize = 12f
            alpha = 0.72f
            setPadding(0, dp(4), 0, dp(10))
        }
        root.addView(status)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        timeline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(28), dp(12), dp(24))
        }
        timeline.addView(TextView(this).apply {
            text = "当前没有接入任何来源"
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        timeline.addView(TextView(this).apply {
            text = "来源配置、接口适配、采集任务和时间线功能将在通用框架中统一实现。此版本不预置 CNN、联合国或其他来源。"
            textSize = 13f
            alpha = 0.72f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        scroll.addView(timeline)
        root.addView(scroll)

        setContentView(root)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
