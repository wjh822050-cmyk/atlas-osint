package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(createShell())
    }

    private fun createShell(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(32))
        }

        content.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
        })

        content.addView(TextView(this).apply {
            text = "个人公开信息研究平台"
            textSize = 15f
            alpha = 0.7f
            setPadding(0, dp(8), 0, dp(32))
        })

        content.addView(TextView(this).apply {
            text = "项目基础框架"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(16))
        })

        listOf(
            "研究任务",
            "研究问题拆解",
            "公开信息采集计划",
            "公开资料发现与采集",
            "资料管理与分析"
        ).forEach { module ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                setBackgroundColor(0xFFF2F4F7.toInt())
            }
            item.addView(TextView(this).apply {
                text = module
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            })
            item.addView(TextView(this).apply {
                text = "尚未启用"
                textSize = 13f
                alpha = 0.65f
                setPadding(0, dp(6), 0, 0)
            })
            content.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }

        content.addView(TextView(this).apply {
            text = "当前版本仅保留应用入口与模块占位。所有业务功能、数据处理和网络采集均未启用。"
            textSize = 13f
            alpha = 0.65f
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })

        return ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
