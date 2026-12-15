package com.atlasosint.app

import java.util.concurrent.atomic.AtomicLong

/**
 * One process-wide refresh lease shared by the foreground activity and WorkManager.
 * A foreground request that meets a busy worker is resumed when its lease ends,
 * unless that worker already found and saved new articles.
 */
internal object NewsRefreshGate {
    private val nextToken = AtomicLong(0L)
    private var activeToken = 0L
    private var pendingForegroundCallback: ((shouldRefresh: Boolean) -> Unit)? = null
    private var lastReleaseShouldResume = true

    fun tryAcquire(onBusy: ((shouldRefresh: Boolean) -> Unit)? = null): Long? {
        val token = nextToken.incrementAndGet()
        var callbackToRun: ((Boolean) -> Unit)? = null
        var shouldResume = true
        synchronized(this) {
            if (activeToken == 0L) {
                activeToken = token
                return token
            }
            if (onBusy != null) {
                pendingForegroundCallback = onBusy
                // The active lease may have been released just before this request
                // entered the monitor; honor that round's stop/continue decision.
                if (activeToken == 0L) {
                    callbackToRun = pendingForegroundCallback
                    pendingForegroundCallback = null
                    shouldResume = lastReleaseShouldResume
                }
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
