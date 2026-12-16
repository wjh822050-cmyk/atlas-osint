package com.atlasosint.app

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewsRefreshSchedulerTest {
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
    }

    @Test
    fun schedulerRegistersUniqueImmediateOneTimeConnectedWork() {
        val context = RuntimeEnvironment.getApplication()

        NewsRefreshScheduler.schedule(context)
        val infos = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get()

        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
        assertEquals(NewsRefreshWorker::class.java.name, infos.single().workerClassName)
        assertEquals(NetworkType.CONNECTED, infos.single().constraints.requiredNetworkType)
        assertEquals(null, infos.single().periodicityInfo)
    }

    @Test
    fun schedulingTwiceKeepsTheExistingUniqueChain() {
        val context = RuntimeEnvironment.getApplication()
        NewsRefreshScheduler.schedule(context)
        val first = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get().single()

        NewsRefreshScheduler.schedule(context)
        val second = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get().single()

        assertEquals(first.id, second.id)
    }

    @Test
    fun successfulEmptyRoundCanAppendTheNextOneTimeRequest() {
        val context = RuntimeEnvironment.getApplication()
        NewsRefreshScheduler.schedule(context)
        NewsRefreshScheduler.scheduleNextRound(context)

        val infos = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(2, infos.size)
        assertTrue(infos.all { it.workerClassName == NewsRefreshWorker::class.java.name })
        assertTrue(infos.any { it.state == WorkInfo.State.BLOCKED })
    }

    @Test
    fun schedulingCancelsLegacyChainsAndPeriodicWork() {
        val context = RuntimeEnvironment.getApplication()
        val delayedConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()
        val legacyOneTime = OneTimeWorkRequestBuilder<NewsRefreshWorker>()
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(delayedConstraints)
            .build()
        val legacyPeriodic = PeriodicWorkRequestBuilder<NewsRefreshWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(delayedConstraints)
            .build()
        val legacyV3 = PeriodicWorkRequestBuilder<NewsRefreshWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(delayedConstraints)
            .build()

        workManager.enqueueUniqueWork(
            NewsRefreshScheduler.LEGACY_CHAIN_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            legacyOneTime
        ).result.get()
        workManager.enqueueUniquePeriodicWork(
            NewsRefreshScheduler.LEGACY_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.REPLACE,
            legacyPeriodic
        ).result.get()
        workManager.enqueueUniquePeriodicWork(
            NewsRefreshScheduler.LEGACY_PERIODIC_V3_WORK_NAME,
            ExistingPeriodicWorkPolicy.REPLACE,
            legacyV3
        ).result.get()

        NewsRefreshScheduler.schedule(context)

        for (name in listOf(
            NewsRefreshScheduler.LEGACY_CHAIN_WORK_NAME,
            NewsRefreshScheduler.LEGACY_PERIODIC_WORK_NAME,
            NewsRefreshScheduler.LEGACY_PERIODIC_V3_WORK_NAME
        )) {
            val oldWork = workManager.getWorkInfosForUniqueWork(name).get()
            assertTrue(oldWork.isNotEmpty())
            assertTrue(oldWork.all { it.state == WorkInfo.State.CANCELLED })
        }
    }

    @Test
    fun newArticlesCanStopTheCurrentAndLegacyBackgroundChains() {
        val context = RuntimeEnvironment.getApplication()
        NewsRefreshScheduler.schedule(context)
        NewsRefreshScheduler.stopBackgroundRefresh(context)

        val current = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get()
        assertTrue(current.isNotEmpty())
        assertTrue(current.all { it.state == WorkInfo.State.CANCELLED })
    }
}
