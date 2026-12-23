package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Remove data owned by the retired feed and investigation features.
        getSharedPreferences("atlas_ntd_timeline", MODE_PRIVATE).edit().clear().apply()
        deleteDatabase("atlas_research.db")

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        content.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        content.addView(TextView(this).apply {
            text = "全球公开信息平台"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        })

        content.addView(TextView(this).apply {
            text = "基础空壳"
            textSize = 13f
            alpha = 0.6f
            gravity = Gravity.CENTER
        })

        setContentView(content)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
