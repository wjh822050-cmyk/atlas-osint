package com.atlasosint.app

import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.net.URL
import java.security.Principal
import java.security.cert.Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NewsRefreshWorkerLifecycleTest {

    @Test
    fun cancellingWorkerRefreshInterruptsBlockingCollection() = runBlocking {
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val job: Job = launch(Dispatchers.IO) {
            runCancellableRefresh {
                started.countDown()
                try {
                    CountDownLatch(1).await()
                } catch (error: InterruptedException) {
                    interrupted.countDown()
                    throw error
                }
            }
        }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertTrue("blocking collection should be interrupted on cancellation",
            interrupted.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun workerCleanupDisconnectsConnectionsAndStopsBothExecutors() {
        var disconnected = false
        val connection = object : HttpsURLConnection(URL("https://example.com")) {
            override fun disconnect() { disconnected = true }
            override fun usingProxy() = false
            override fun connect() {}
            override fun getCipherSuite(): String = ""
            override fun getLocalCertificates(): Array<Certificate>? = null
            override fun getServerCertificates(): Array<Certificate> = emptyArray()
            override fun getPeerPrincipal(): Principal? = null
            override fun getLocalPrincipal(): Principal? = null
        }
        val feeds = Executors.newFixedThreadPool(1)
        val pages = Executors.newFixedThreadPool(1)

        NewsRefreshWorkerCleanup.close(listOf(connection), feeds, pages)

        assertTrue(disconnected)
        assertTrue(feeds.isShutdown)
        assertTrue(pages.isShutdown)
    }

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
