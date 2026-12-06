package com.atlasosint.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Bounded exponential backoff policy for future API/provider calls. */
class RetryPolicy(
    private val maxRetries: Int = 3,
    private val initialDelayMillis: Long = 500,
    private val maxDelayMillis: Long = 8_000
) {
    init {
        require(maxRetries in 0..5)
        require(initialDelayMillis >= 0)
        require(maxDelayMillis >= initialDelayMillis)
    }

    fun delayBeforeRetry(retryNumber: Int): Long? {
        if (retryNumber !in 1..maxRetries) return null
        var delay = initialDelayMillis
        repeat(retryNumber - 1) { delay = (delay * 2).coerceAtMost(maxDelayMillis) }
        return delay.coerceAtMost(maxDelayMillis)
    }

    fun isRetryable(error: Throwable): Boolean {
        if (error is CancellationException || error is SSLException) return false
        return error is SocketTimeoutException || error is UnknownHostException || error is IOException
    }

    suspend fun <T> execute(block: suspend () -> T): T {
        var retries = 0
        while (true) {
            try {
                return block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val wait = delayBeforeRetry(retries + 1)
                if (wait == null || !isRetryable(error)) throw error
                retries += 1
                delay(wait)
            }
        }
    }
}
