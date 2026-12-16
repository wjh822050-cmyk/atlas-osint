package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshDecisionTest {
    @Test
    fun anyNewlyInsertedArticleStopsAutomaticCollection() {
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(1, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun aNewArticleStopsEvenWhenAnotherSourceFailed() {
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(2, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun pendingDiscoveryFromAnInterruptedEarlierRoundStillStopsAfterCurrentRound() {
        // The durable pending count is passed as the new-article count after the next
        // complete round, even if this round itself inserted no additional rows.
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(1, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun completelySuccessfulRoundWithoutNewArticlesContinuesImmediately() {
        assertEquals(
            NewsRefreshDecision.CONTINUE_IMMEDIATELY,
            NewsRefreshDecision.decide(0, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun duplicateOldArticlesCountAsNoNewInsertions() {
        assertEquals(
            NewsRefreshDecision.CONTINUE_IMMEDIATELY,
            NewsRefreshDecision.decide(0, succeededSources = 3, failedSources = 0, totalSources = 3)
        )
    }

    @Test
    fun partialSourceFailureIsRetriedInsteadOfBeingTreatedAsNoNews() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE,
            NewsRefreshDecision.decide(0, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun allSourcesFailUsesRetryDecision() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE,
            NewsRefreshDecision.decide(0, succeededSources = 0, failedSources = 5, totalSources = 5)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun inconsistentSourceCountsAreRejected() {
        NewsRefreshDecision.decide(0, succeededSources = 4, failedSources = 0, totalSources = 5)
    }
}
