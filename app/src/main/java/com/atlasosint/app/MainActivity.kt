package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var timeline: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        showShell()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(7), dp(4), dp(7))
        }

    private fun showShell() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setBackgroundColor(0xFFF3F6F9.toInt())
        }

        page.addView(label("ATLAS OSINT", 24f, 0xFF243447.toInt(), true))
        page.addView(label("公开信息搜集与情报分析工作台", 13f, 0xFF738195.toInt()))

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toolbar.addView(label("工作区", 19f, 0xFF145A86.toInt(), true), LinearLayout.LayoutParams(0, -2, 1f))
        val refresh = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener {
                status.text = "当前为空壳：尚未配置数据源和采集任务。"
            }
        }
        toolbar.addView(refresh)
        page.addView(toolbar)

        status = label("空壳已就绪。当前没有后台采集、自动刷新或外部数据请求。", 12f, 0xFF66758A.toInt())
        page.addView(status)

        page.addView(label("情报时间线", 17f, 0xFF243447.toInt(), true))
        timeline = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        timeline.addView(label("暂无数据", 14f, 0xFF738195.toInt(), true))
        timeline.addView(label("数据源、采集器、解析器和存储功能已从此空壳版本中移除。", 12f, 0xFF738195.toInt()))
        page.addView(timeline, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this)
        scroll.addView(page)
        setContentView(scroll)
    }
}
