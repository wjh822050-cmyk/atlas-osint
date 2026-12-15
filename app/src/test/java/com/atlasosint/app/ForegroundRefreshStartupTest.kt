package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundRefreshStartupTest {
    @Test
    fun immediateRefreshStartsBeforeBackgroundScheduling() {
        val calls = mutableListOf<String>()

        ForegroundRefreshStartup.start(
            startImmediate = { calls += "immediate" },
            scheduleBackground = { calls += "schedule" },
            onScheduleFailure = { error -> throw AssertionError(error) }
        )

        assertEquals(listOf("immediate", "schedule"), calls)
    }

    @Test
    fun backgroundSchedulingFailureDoesNotCancelImmediateRefresh() {
        var immediateStarted = false
        var reportedFailure: Exception? = null

        ForegroundRefreshStartup.start(
            startImmediate = { immediateStarted = true },
            scheduleBackground = { throw IllegalStateException("WorkManager unavailable") },
            onScheduleFailure = { reportedFailure = it }
        )

        assertTrue(immediateStarted)
        assertEquals("WorkManager unavailable", reportedFailure?.message)
    }
}
