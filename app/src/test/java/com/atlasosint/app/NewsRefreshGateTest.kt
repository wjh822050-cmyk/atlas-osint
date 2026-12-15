package com.atlasosint.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
}
