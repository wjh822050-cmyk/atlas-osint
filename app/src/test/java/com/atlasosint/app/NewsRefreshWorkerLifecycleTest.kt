package com.atlasosint.app

import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NewsRefreshWorkerLifecycleTest {
    @Test
    fun workerSkipsDuplicateNetworkRoundWhenForegroundOwnsRefreshLease() {
        val foregroundToken = NewsRefreshGate.tryAcquire()
        assertNotNull(foregroundToken)
        try {
            val context = RuntimeEnvironment.getApplication()
            val worker = TestListenableWorkerBuilder<NewsRefreshWorker>(context).build()

            val result = runBlocking { worker.doWork() }

            assertTrue(result is ListenableWorker.Result.Success)
        } finally {
            NewsRefreshGate.release(foregroundToken!!)
        }
    }
}
