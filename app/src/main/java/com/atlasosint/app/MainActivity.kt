package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Minimal ATLAS OSINT application shell.
 *
 * Deliberately contains no bundled sources, feeds, API endpoints, network
 * requests, background refresh jobs, or preloaded timeline items.
 * Data domains and source connectors can be added as separate modules later.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        buildShell()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }

        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 21f
            setTextColor(0xFF172333.toInt())
            setPadding(dp(2), dp(8), dp(2), dp(8))
        })

        root.addView(TextView(this).apply {
            text = "公开信息研究平台"
            textSize = 12f
            setTextColor(0xFF738195.toInt())
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        val divider = TextView(this).apply {
            setBackgroundColor(0xFFDCE3EA.toInt())
            height = dp(1)
        }
        root.addView(divider)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }
        val emptyState = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(36), dp(20), dp(36))
        }
        emptyState.addView(TextView(this).apply {
            text = "暂无内容"
            textSize = 17f
            setTextColor(0xFF46566A.toInt())
            gravity = Gravity.CENTER
        })
        emptyState.addView(TextView(this).apply {
            text = "当前为基础空壳。尚未配置数据来源或采集任务。"
            textSize = 12f
            setTextColor(0xFF8793A3.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        scroll.addView(emptyState)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
