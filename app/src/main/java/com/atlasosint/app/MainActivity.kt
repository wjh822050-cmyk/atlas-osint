package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.View

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        setContentView(View(this).apply {
            setBackgroundColor(0xFFFFFFFF.toInt())
        })
    }
}
