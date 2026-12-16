package com.atlasosint.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshGateTest {
    @Test
    fun onlyOneRefreshOwnsTheGateAndStaleReleaseCannotUnlockANewerOwner() {
        val firstToken = NewsRefreshGate.tryAcquire()
        assertNotNull(firstToken)
        assertNull(NewsRefreshGate.tryAcquire())

        assertTrue(NewsRefreshGate.release(firstToken!!))
        val secondToken = NewsRefreshGate.tryAcquire()
        assertNotNull(secondToken)

        // Cleanup from the previous refresh must not release the current owner.
        assertFalse(NewsRefreshGate.release(firstToken))
        assertNull(NewsRefreshGate.tryAcquire())

        assertTrue(NewsRefreshGate.release(secondToken!!))
        val thirdToken = NewsRefreshGate.tryAcquire()
        assertNotNull(thirdToken)
        assertTrue(NewsRefreshGate.release(thirdToken!!))
    }
    @Test
    fun failedWorkerLeaseResumesPendingForegroundLaunch() {
        val workerToken = NewsRefreshGate.tryAcquire()
        assertNotNull(workerToken)
        var shouldRefresh: Boolean? = null
        val callback: (Boolean) -> Unit = { shouldRefresh = it }

        assertNull(NewsRefreshGate.tryAcquire(callback))
        assertEquals(null, shouldRefresh)

        assertTrue(NewsRefreshGate.release(workerToken!!, resumePending = true))
        assertEquals(true, shouldRefresh)
    }

    @Test
    fun partialSourceFailureReleasesGateAndResumesPendingForegroundRequest() {
        val workerToken = NewsRefreshGate.tryAcquire()
        assertNotNull(workerToken)
        var shouldRefresh: Boolean? = null
        val callback: (Boolean) -> Unit = { shouldRefresh = it }

        assertNull(NewsRefreshGate.tryAcquire(callback))
        val decision = NewsRefreshDecision.decide(
            savedArticleCount = 0, succeededSources = 4, failedSources = 1, totalSources = 5
        )
        val resumePending = decision == NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE
        assertTrue(NewsRefreshGate.release(workerToken!!, resumePending = resumePending))
        assertEquals(true, shouldRefresh)
    }

    @Test
    fun pendingForegroundRequestCanBeCancelledWhenActivityStops() {
        val workerToken = NewsRefreshGate.tryAcquire()
        assertNotNull(workerToken)
        var resumed = 0
        val callback: (Boolean) -> Unit = { _ -> resumed++ }

        assertNull(NewsRefreshGate.tryAcquire(callback))
        NewsRefreshGate.cancelPending(callback)
        assertTrue(NewsRefreshGate.release(workerToken!!))
        assertEquals(0, resumed)
    }

    @Test
    fun workerThatSavedNewArticlesSuppressesQueuedForegroundFetch() {
        val workerToken = NewsRefreshGate.tryAcquire()
        assertNotNull(workerToken)
        var shouldRefresh: Boolean? = null
        val callback: (Boolean) -> Unit = { shouldRefresh = it }

        assertNull(NewsRefreshGate.tryAcquire(callback))
        assertTrue(NewsRefreshGate.release(workerToken!!, resumePending = false))
        assertEquals(false, shouldRefresh)
    }

    @Test
    fun successfulBackgroundRoundWithNoNewArticlesSatisfiesPendingRequestWithoutDuplicateFetch() {
        val workerToken = NewsRefreshGate.tryAcquire()
        assertNotNull(workerToken)
        var shouldRefresh: Boolean? = null
        val callback: (Boolean) -> Unit = { shouldRefresh = it }

        assertEquals(
            NewsRefreshDecision.CONTINUE_IMMEDIATELY,
            NewsRefreshDecision.decide(
                savedArticleCount = 0, succeededSources = 5, failedSources = 0, totalSources = 5
            )
        )
        assertNull(NewsRefreshGate.tryAcquire(callback))
        assertTrue(NewsRefreshGate.release(workerToken!!, resumePending = false))
        assertEquals(false, shouldRefresh)
    }

}
