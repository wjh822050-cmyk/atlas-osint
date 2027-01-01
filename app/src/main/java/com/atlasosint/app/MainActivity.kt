package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Minimal ATLAS OSINT shell with the previous source definitions restored.
 * Source entries are shown locally only; no network requests are made.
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
            setPadding(dp(2), dp(8), dp(2), dp(4))
        })
        root.addView(TextView(this).apply {
            text = "基础空壳 · 已恢复 " + AtlasSourceCatalog.sources.size + " 个来源配置"
            textSize = 12f
            setTextColor(0xFF738195.toInt())
            setPadding(dp(2), 0, dp(2), dp(12))
        })
        root.addView(TextView(this).apply {
            setBackgroundColor(0xFFDCE3EA.toInt())
            height = dp(1)
        })
        root.addView(TextView(this).apply {
            text = "来源配置（仅本地展示，不自动采集）"
            textSize = 14f
            setTextColor(0xFF46566A.toInt())
            setPadding(dp(2), dp(12), dp(2), dp(8))
        })
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        AtlasSourceCatalog.sources.forEachIndexed { index, source ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(9), dp(4), dp(9))
            }
            item.addView(TextView(this).apply {
                text = (index + 1).toString() + ". " + source.name
                textSize = 13f
                setTextColor(0xFF263648.toInt())
            })
            item.addView(TextView(this).apply {
                text = source.url
                textSize = 10f
                setTextColor(0xFF7A8796.toInt())
                setPadding(0, dp(3), 0, 0)
            })
            list.addView(item)
            list.addView(TextView(this).apply {
                setBackgroundColor(0xFFE6EBF0.toInt())
                height = dp(1)
            })
        }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
