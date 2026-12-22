package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.View

/**
 * Minimal application shell.
 *
 * Feature modules are intentionally absent. New capabilities should be added
 * behind independent, testable boundaries instead of restoring the old
 * news-aggregation implementation.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        setContentView(View(this))
    }
}
