package com.atlasosint.app

/**
 * Coordinates the immediate foreground refresh and its recurring timer.
 * The Activity calls start from onStart and stop from onStop.
 */
internal class ForegroundRefreshSession(
    private val ticker: ForegroundRefreshTicker,
    private val refreshImmediately: () -> Unit
) {
    fun start() {
        ticker.start()
        refreshImmediately()
    }

    fun stop() {
        ticker.stop()
    }
}
