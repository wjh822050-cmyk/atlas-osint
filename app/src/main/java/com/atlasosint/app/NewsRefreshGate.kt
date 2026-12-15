package com.atlasosint.app

import java.util.concurrent.atomic.AtomicLong

/**
 * One process-wide refresh lease shared by the foreground activity and WorkManager.
 * A foreground request that meets a busy refresh is resumed when its lease ends
 * unsuccessfully; a complete successful source round satisfies the pending request.
 */
internal object NewsRefreshGate {
    private val nextToken = AtomicLong(0L)
    @Volatile private var activeToken = 0L
    private var pendingForegroundCallback: ((shouldRefresh: Boolean) -> Unit)? = null
    private var lastReleaseShouldResume = true

    fun tryAcquire(onBusy: ((shouldRefresh: Boolean) -> Unit)? = null): Long? {
        val token = nextToken.incrementAndGet()
        val observedBusyLease = activeToken != 0L
        var callbackToRun: ((Boolean) -> Unit)? = null
        var shouldResume = true
        synchronized(this) {
            if (activeToken == 0L) {
                if (observedBusyLease && onBusy != null) {
                    // The lease ended between the initial observation and this lock.
                    callbackToRun = onBusy
                    shouldResume = lastReleaseShouldResume
                } else {
                    activeToken = token
                    return token
                }
            } else if (onBusy != null) {
                pendingForegroundCallback = onBusy
            }
        }
        callbackToRun?.invoke(shouldResume)
        return null
    }

    fun cancelPending(callback: (Boolean) -> Unit) {
        synchronized(this) {
            if (pendingForegroundCallback === callback) pendingForegroundCallback = null
        }
    }

    fun release(token: Long, resumePending: Boolean = true): Boolean {
        val callback = synchronized(this) {
            if (activeToken != token) return false
            activeToken = 0L
            lastReleaseShouldResume = resumePending
            pendingForegroundCallback.also { pendingForegroundCallback = null }
        }
        callback?.invoke(resumePending)
        return true
    }
}
