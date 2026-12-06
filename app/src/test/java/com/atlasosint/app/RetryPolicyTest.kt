package com.atlasosint.app

import com.atlasosint.app.core.network.RetryPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.net.ssl.SSLException

class RetryPolicyTest {
    @Test
    fun calculatesBoundedExponentialBackoff() {
        val policy = RetryPolicy(maxRetries = 4, initialDelayMillis = 100, maxDelayMillis = 500)
        assertEquals(100L, policy.delayBeforeRetry(1))
        assertEquals(200L, policy.delayBeforeRetry(2))
        assertEquals(400L, policy.delayBeforeRetry(3))
        assertEquals(500L, policy.delayBeforeRetry(4))
        assertEquals(null, policy.delayBeforeRetry(5))
    }

    @Test
    fun retriesTransientIoFailuresOnly() = runBlocking {
        val policy = RetryPolicy(maxRetries = 2, initialDelayMillis = 0, maxDelayMillis = 0)
        var calls = 0
        val result = policy.execute {
            calls += 1
            if (calls < 3) throw IOException("temporary offline")
            "restored"
        }
        assertEquals("restored", result)
        assertEquals(3, calls)
    }

    @Test
    fun doesNotRetryTlsOrProgrammingErrors() {
        val policy = RetryPolicy()
        assertFalse(policy.isRetryable(SSLException("certificate failure")))
        assertFalse(policy.isRetryable(IllegalStateException("programming error")))
        assertTrue(policy.isRetryable(IOException("network unavailable")))
    }
}
