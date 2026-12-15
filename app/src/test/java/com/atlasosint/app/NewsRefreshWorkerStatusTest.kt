package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshWorkerStatusTest {
    @Test
    fun partialSourceFailureIsVisibleInWorkManagerOutput() {
        val output = NewsRefreshWorkerStatus.forSourceRound(
            NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL,
            succeededSources = 4,
            failedSources = 1
        )

        assertEquals("partial_source_failure", output.getString("refresh_status", null))
        assertEquals(4, output.getInt("succeeded_source_count", -1))
        assertEquals(1, output.getInt("failed_source_count", -1))
    }

    @Test
    fun successfulRoundIsReportedAsComplete() {
        val output = NewsRefreshWorkerStatus.forSourceRound(
            NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL,
            succeededSources = 5,
            failedSources = 0
        )

        assertEquals("complete", output.getString("refresh_status"))
        assertEquals(0, output.getInt("failed_source_count"))
    }

    @Test
    fun operationalFailureIsReportedAndErrorTextIsBounded() {
        val output = NewsRefreshWorkerStatus.forFailure(
            IllegalStateException("x".repeat(800))
        )

        assertEquals("error", output.getString("refresh_status"))
        assertEquals(500, output.getString("error_message", null)?.length)
    }
}
