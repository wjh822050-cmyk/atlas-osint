package com.atlasosint.app

import java.util.concurrent.atomic.AtomicLong

/**
 * Prevents foreground and WorkManager refreshes from collecting the same sources concurrently.
 * Tokens make stale cleanup safe: an old activity cannot release a newer worker's lock.
 */
internal object NewsRefreshGate {
    private val nextToken = AtomicLong(0L)
    private val activeToken = AtomicLong(0L)

    fun tryAcquire(): Long? {
        val token = nextToken.incrementAndGet()
        return if (activeToken.compareAndSet(0L, token)) token else null
    }

    fun release(token: Long): Boolean = activeToken.compareAndSet(token, 0L)
}
