package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshDecisionTest {
    @Test
    fun anyActuallySavedNewArticleStopsEvenWhenAnotherSourceFailed() {
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(savedArticleCount = 1, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun fullySuccessfulRoundWithNoNewArticlesContinuesRefreshing() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_NO_NEW_ARTICLES,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 5, failedSources = 0, totalSources = 5)
        )
    }

    @Test
    fun onlyAnEmptySuccessfulRoundSchedulesAnotherForegroundRound() {
        assertEquals(true, NewsRefreshDecision.RETRY_AFTER_NO_NEW_ARTICLES.shouldContinueForegroundRefresh())
        assertEquals(false, NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES.shouldContinueForegroundRefresh())
        assertEquals(false, NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE.shouldContinueForegroundRefresh())
    }

    @Test
    fun duplicateOldArticlesAreTreatedAsNoNewArticlesAndContinueRefreshing() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_NO_NEW_ARTICLES,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 3, failedSources = 0, totalSources = 3)
        )
    }

    @Test
    fun partialSourceFailureDoesNotMasqueradeAsAnEmptySuccessfulRound() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 4, failedSources = 1, totalSources = 5)
        )
    }

    @Test
    fun allSourcesFailUsesFailureRetry() {
        assertEquals(
            NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE,
            NewsRefreshDecision.decide(savedArticleCount = 0, succeededSources = 0, failedSources = 5, totalSources = 5)
        )
    }
}
