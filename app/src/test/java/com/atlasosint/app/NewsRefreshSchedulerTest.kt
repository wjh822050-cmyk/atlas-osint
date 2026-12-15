package com.atlasosint.app

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun schedulerRegistersOneUniquePeriodicConnectedWorkWithFixedIntervalAndFlex() {
        val context = RuntimeEnvironment.getApplication()

        NewsRefreshScheduler.schedule(context)
        val first = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, first.size)

        val info = first.single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NewsRefreshWorker::class.java.name, info.workerClassName)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(
            TimeUnit.MINUTES.toMillis(15),
            info.periodicityInfo?.repeatIntervalMillis
        )
        assertEquals(
            TimeUnit.MINUTES.toMillis(5),
            info.periodicityInfo?.flexIntervalMillis
        )

        NewsRefreshScheduler.schedule(context)
        val second = workManager.getWorkInfosForUniqueWork(NewsRefreshScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, second.size)
        assertEquals(info.id, second.single().id)
    }

    @Test
    fun schedulingCancelsBothLegacyRefreshChains() {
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

        NewsRefreshScheduler.schedule(context)

        val oldChain = workManager
            .getWorkInfosForUniqueWork(NewsRefreshScheduler.LEGACY_CHAIN_WORK_NAME).get()
        val oldPeriodic = workManager
            .getWorkInfosForUniqueWork(NewsRefreshScheduler.LEGACY_PERIODIC_WORK_NAME).get()

        assertTrue(oldChain.isNotEmpty())
        assertTrue(oldChain.all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(oldPeriodic.isNotEmpty())
        assertTrue(oldPeriodic.all { it.state == WorkInfo.State.CANCELLED })
    }
}
