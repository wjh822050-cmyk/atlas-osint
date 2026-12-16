package com.atlasosint.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Background collection follows the same conditional chain as foreground:
 * an empty successful round appends another one-time request; a new article
 * ends the chain; source failures are retried by WorkManager backoff.
 */
object NewsRefreshScheduler {
    internal const val UNIQUE_WORK_NAME = "atlas-news-background-refresh-chain-v4"
    internal const val LEGACY_CHAIN_WORK_NAME = "atlas-news-background-refresh-v2"
    internal const val LEGACY_PERIODIC_WORK_NAME = "atlas-news-background-refresh"
    internal const val LEGACY_PERIODIC_V3_WORK_NAME = "atlas-news-background-refresh-periodic-v3"

    fun schedule(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(LEGACY_CHAIN_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_V3_WORK_NAME)
        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            buildRequest()
        )
    }

    internal fun scheduleNextRound(context: Context) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildRequest()
        )
    }

    fun stopBackgroundRefresh(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_CHAIN_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_V3_WORK_NAME)
    }

    private fun buildRequest() = OneTimeWorkRequestBuilder<NewsRefreshWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        )
        .setBackoffCriteria(
            BackoffPolicy.EXPONENTIAL,
            REFRESH_FAILURE_BACKOFF_SECONDS,
            TimeUnit.SECONDS
        )
        .build()

    internal const val REFRESH_FAILURE_BACKOFF_SECONDS = 30L
}
