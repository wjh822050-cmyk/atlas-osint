package com.atlasosint.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.concurrent.FutureTask
import java.util.concurrent.Callable

class ActiveRefreshTaskRegistryTest {
    @Test
    fun stopCancelsEveryRegisteredTaskAndRejectsLateRegistration() {
        val registry = ActiveRefreshTaskRegistry()
        val session = registry.startSession()
        val active = FutureTask(Callable { 1 })
        assertTrue(registry.register(session, listOf(active)))

        registry.stopAndCancel()
        assertTrue(active.isCancelled)

        val late = FutureTask(Callable { 2 })
        assertFalse(registry.register(session, listOf(late)))
        assertTrue(late.isCancelled)
        assertNull(registry.currentSession())
    }

    @Test
    fun previousForegroundSessionCannotRegisterTasksAfterReentry() {
        val registry = ActiveRefreshTaskRegistry()
        val oldSession = registry.startSession()
        registry.stopAndCancel()
        val newSession = registry.startSession()
        assertNotNull(newSession)
        assertTrue(newSession != oldSession)

        val staleTask = FutureTask(Callable { 1 })
        assertFalse(registry.register(oldSession, listOf(staleTask)))
        assertTrue(staleTask.isCancelled)

        val currentTask = FutureTask(Callable { 2 })
        assertTrue(registry.register(newSession, listOf(currentTask)))
        registry.stopAndCancel()
        assertTrue(currentTask.isCancelled)
    }
}
