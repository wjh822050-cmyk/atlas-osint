package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val placeholder = TextView(this).apply {
            text = "ATLAS OSINT\n\n基础工程已就绪\n等待重新定义方向"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }

        setContentView(placeholder)
    }
}
