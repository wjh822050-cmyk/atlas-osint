package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFFF7F8FA.toInt())
        }

        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 26f
            setTextColor(0xFF172033.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = "基础框架已就绪"
            textSize = 16f
            setTextColor(0xFF596579.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 8)
        })

        root.addView(TextView(this).apply {
            text = "功能模块尚未接入"
            textSize = 13f
            setTextColor(0xFF8792A2.toInt())
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = "台海局势"
            textSize = 14f
            setTextColor(0xFF245A8D.toInt())
            setPadding(20, 10, 20, 10)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 24f
                setStroke(1, 0xFFB8CDE0.toInt())
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
            layoutParams = params
        })

        setContentView(root)
    }
}
