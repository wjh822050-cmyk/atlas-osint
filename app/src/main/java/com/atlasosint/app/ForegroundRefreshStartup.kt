package com.atlasosint.app

/**
 * Keeps foreground startup independent from WorkManager initialization.
 * A background scheduling failure is reported but never suppresses the
 * immediate user-visible collection.
 */
internal object ForegroundRefreshStartup {
    fun start(
        startImmediate: () -> Unit,
        scheduleBackground: () -> Unit,
        onScheduleFailure: (Exception) -> Unit
    ) {
        startImmediate()
        try {
            scheduleBackground()
        } catch (error: Exception) {
            onScheduleFailure(error)
        }
    }
}
