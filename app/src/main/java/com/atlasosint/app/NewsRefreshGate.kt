package com.atlasosint.app

import java.util.concurrent.atomic.AtomicLong

/**
 * One process-wide refresh lease shared by the foreground activity and WorkManager.
 * A foreground request that meets a busy worker is queued and resumed when its lease ends.
 */
internal object NewsRefreshGate {
    private val nextToken = AtomicLong(0L)
    private val activeToken = AtomicLong(0L)
    @Volatile private var pendingForegroundCallback: (() -> Unit)? = null

    fun tryAcquire(onBusy: (() -> Unit)? = null): Long? {
        val token = nextToken.incrementAndGet()
        if (activeToken.compareAndSet(0L, token)) return token
        if (onBusy != null) {
            var runNow: (() -> Unit)? = null
            synchronized(this) {
                pendingForegroundCallback = onBusy
                if (activeToken.get() == 0L) {
                    runNow = pendingForegroundCallback
                    pendingForegroundCallback = null
                }
            }
            runNow?.invoke()
        }
        return null
    }

    fun cancelPending(callback: () -> Unit) {
        synchronized(this) {
            if (pendingForegroundCallback === callback) pendingForegroundCallback = null
        }
    }

    fun release(token: Long): Boolean {
        if (!activeToken.compareAndSet(token, 0L)) return false
        val callback = synchronized(this) {
            pendingForegroundCallback.also { pendingForegroundCallback = null }
        }
        callback?.invoke()
        return true
    }
}
