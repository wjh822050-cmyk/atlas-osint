package com.atlasosint.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * One fixed-interval background schedule. A successful empty round waits for
 * the next periodic window; it never appends another immediate one-time request.
 */
object NewsRefreshScheduler {
    private const val UNIQUE_WORK_NAME = "atlas-news-background-refresh-periodic-v3"
    private const val LEGACY_CHAIN_WORK_NAME = "atlas-news-background-refresh-v2"
    private const val LEGACY_PERIODIC_WORK_NAME = "atlas-news-background-refresh"
    fun schedule(context: Context) {
        val appContext = context.applicationContext
        val workManager = WorkManager.getInstance(appContext)
        workManager.cancelUniqueWork(LEGACY_CHAIN_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            buildRequest()
        )
    }

    fun resumeAutoRefresh(context: Context) {
        schedule(context)
    }

    private fun buildRequest() = PeriodicWorkRequestBuilder<NewsRefreshWorker>(
        REFRESH_INTERVAL_MINUTES, TimeUnit.MINUTES,
        REFRESH_FLEX_MINUTES, TimeUnit.MINUTES
    )
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        )
        .build()

    internal const val REFRESH_INTERVAL_MINUTES = 15L
    internal const val REFRESH_INTERVAL_MILLIS = REFRESH_INTERVAL_MINUTES * 60 * 1000L
    private const val REFRESH_FLEX_MINUTES = 5L
}
