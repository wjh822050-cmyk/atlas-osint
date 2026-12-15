package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshDecisionTest {
    @Test
    fun foregroundAndBackgroundRefreshShareFifteenMinuteInterval() {
        assertEquals(15L, NewsRefreshScheduler.REFRESH_INTERVAL_MINUTES)
    }

    @Test
    fun savedNewArticlesDoNotStopFutureRefreshes() {
        assertEquals(
            NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 1, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun partialSourceFailureRetriesOnTheNextScheduledIntervalEvenIfSomeArticlesWereSaved() {
        assertEquals(
            NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 1, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun fullySuccessfulRoundWithNoNewArticlesWaitsForNextInterval() {
        assertEquals(
            NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun duplicateOldArticlesWaitForNextScheduledInterval() {
        assertEquals(
            NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 3, failedSources = 0, totalSources = 3)
        )
    }

    @Test
    fun partialSourceFailureDoesNotMasqueradeAsAnEmptySuccessfulRound() {
        assertEquals(
            NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun partialSourceFailureRequestsOnePendingForegroundRefresh() {
        assertEquals(
            true,
            NewsRefreshDecision.shouldResumePendingForeground(
                succeededSources = 4, failedSources = 1, totalSources = 5
            )
        )
    }

    @Test
    fun completeSourceRoundDoesNotDuplicatePendingForegroundRefresh() {
        assertEquals(
            false,
            NewsRefreshDecision.shouldResumePendingForeground(
                succeededSources = 5, failedSources = 0, totalSources = 5
            )
        )
    }

    @Test
    fun allSourcesFailRequestsPendingForegroundRefresh() {
        assertEquals(
            true,
            NewsRefreshDecision.shouldResumePendingForeground(
                succeededSources = 0, failedSources = 5, totalSources = 5
            )
        )
    }

    @Test
    fun allSourcesFailUsesFailureRetry() {
        assertEquals(
            NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 0, failedSources = 5, totalSources = 5)
        )
    }
}
