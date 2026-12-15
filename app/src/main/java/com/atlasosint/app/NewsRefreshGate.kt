package com.atlasosint.app

import java.util.concurrent.atomic.AtomicBoolean

/** Prevents foreground and WorkManager refreshes from collecting the same sources concurrently. */
internal object NewsRefreshGate {
    private val inProgress = AtomicBoolean(false)

    fun tryAcquire(): Boolean = inProgress.compareAndSet(false, true)

    fun release() {
        inProgress.set(false)
    }
}
