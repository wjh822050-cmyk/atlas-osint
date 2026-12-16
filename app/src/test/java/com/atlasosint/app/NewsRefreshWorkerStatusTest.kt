package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshWorkerStatusTest {
    @Test
    fun newArticlesAreReportedAsStoppingAutomaticCollection() {
        val output = NewsRefreshWorkerStatus.forSourceRound(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            succeededSources = 5,
            failedSources = 0
        )

        assertEquals("new_articles_found", output.getString("refresh_status"))
        assertEquals(5, output.getInt("succeeded_source_count", -1))
        assertEquals(0, output.getInt("failed_source_count", -1))
    }

    @Test
    fun successfulEmptyRoundIsReportedAsContinuingImmediately() {
        val output = NewsRefreshWorkerStatus.forSourceRound(
            NewsRefreshDecision.CONTINUE_IMMEDIATELY,
            succeededSources = 5,
            failedSources = 0
        )

        assertEquals("no_new_articles_continue", output.getString("refresh_status"))
        assertEquals(0, output.getInt("failed_source_count", -1))
    }

    @Test
    fun sourceFailureIsReportedSeparately() {
        val output = NewsRefreshWorkerStatus.forSourceRound(
            NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE,
            succeededSources = 4,
            failedSources = 1
        )

        assertEquals("partial_source_failure", output.getString("refresh_status"))
        assertEquals(4, output.getInt("succeeded_source_count", -1))
        assertEquals(1, output.getInt("failed_source_count", -1))
    }

    @Test
    fun operationalFailureTextIsBounded() {
        val output = NewsRefreshWorkerStatus.forFailure(IllegalStateException("x".repeat(800)))

        assertEquals("error", output.getString("refresh_status"))
        assertEquals(500, output.getString("error_message")?.length)
    }
}
