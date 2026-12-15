package com.atlasosint.app

import java.util.concurrent.Future

/**
 * Tracks feed futures against a foreground-session generation.
 * Registration and lifecycle cancellation share one lock so a task submitted
 * concurrently with onStop is either tracked and cancelled or rejected/cancelled.
 */
internal class ActiveRefreshTaskRegistry {
    private val lock = Any()
    private val tasks = LinkedHashSet<Future<*>>()
    private var session = 0L
    private var accepting = false

    fun startSession(): Long = synchronized(lock) {
        session += 1
        accepting = true
        session
    }

    fun currentSession(): Long? = synchronized(lock) {
        if (accepting) session else null
    }

    fun register(sessionId: Long, submitted: Collection<Future<*>>): Boolean =
        synchronized(lock) {
            if (!accepting || sessionId != session) {
                submitted.forEach { it.cancel(true) }
                false
            } else {
                tasks.addAll(submitted)
                true
            }
        }

    fun remove(completed: Collection<Future<*>>) {
        synchronized(lock) { tasks.removeAll(completed.toSet()) }
    }

    fun stopAndCancel() {
        val toCancel = synchronized(lock) {
            accepting = false
            session += 1
            tasks.toList().also { tasks.clear() }
        }
        toCancel.forEach { it.cancel(true) }
    }
}
