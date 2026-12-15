package com.atlasosint.app

import android.os.Handler

/**
 * Repeating foreground-only timer. The owner starts it in onStart and stops
 * it in onStop; starting again always creates one fresh interval, not a burst.
 */
internal class ForegroundRefreshTicker(
    private val handler: Handler,
    private val intervalMillis: Long,
    private val onTickFailure: (Exception) -> Unit = {},
    private val onTick: () -> Unit
) {
    private var running = false

    private val callback = object : Runnable {
        override fun run() {
            if (!running) return
            // Schedule from the tick's start so a slow refresh cannot drift the
            // 15-minute cadence. The next callback is queued before user code runs.
            handler.postDelayed(this, intervalMillis)
            try {
                onTick()
            } catch (error: Exception) {
                // A failed refresh must not permanently kill the repeating timer.
                runCatching { onTickFailure(error) }
            }
        }
    }

    init {
        require(intervalMillis > 0L)
    }

    fun start() {
        stop()
        running = true
        handler.postDelayed(callback, intervalMillis)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(callback)
    }
}
