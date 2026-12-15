package com.atlasosint.app

import java.util.concurrent.atomic.AtomicLong

/**
 * One process-wide refresh lease shared by the foreground activity and WorkManager.
 * A foreground request that meets a busy worker is resumed when its lease ends,
 * unless that worker already found and saved new articles.
 */
internal object NewsRefreshGate {
    private val nextToken = AtomicLong(0L)
    private val activeToken = AtomicLong(0L)
    @Volatile private var pendingForegroundCallback: ((shouldRefresh: Boolean) -> Unit)? = null

    fun tryAcquire(onBusy: ((shouldRefresh: Boolean) -> Unit)? = null): Long? {
        val token = nextToken.incrementAndGet()
        if (activeToken.compareAndSet(0L, token)) return token
        if (onBusy != null) {
            var runNow: ((Boolean) -> Unit)? = null
            synchronized(this) {
                pendingForegroundCallback = onBusy
                if (activeToken.get() == 0L) {
                    runNow = pendingForegroundCallback
                    pendingForegroundCallback = null
                }
            }
            runNow?.invoke(true)
        }
        return null
    }

    fun cancelPending(callback: (Boolean) -> Unit) {
        synchronized(this) {
            if (pendingForegroundCallback === callback) pendingForegroundCallback = null
        }
    }

    fun release(token: Long, resumePending: Boolean = true): Boolean {
        if (!activeToken.compareAndSet(token, 0L)) return false
        val callback = synchronized(this) {
            pendingForegroundCallback.also { pendingForegroundCallback = null }
        }
        callback?.invoke(resumePending)
        return true
    }
}
