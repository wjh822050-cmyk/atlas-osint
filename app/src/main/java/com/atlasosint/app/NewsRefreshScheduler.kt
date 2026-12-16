package com.atlasosint.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object NewsRefreshScheduler {
    private const val UNIQUE_WORK_NAME = "atlas-news-background-refresh-v3"
    private const val PREVIOUS_UNIQUE_WORK_NAME = "atlas-news-background-refresh-v2"
    private const val LEGACY_PERIODIC_WORK_NAME = "atlas-news-background-refresh"

    /**
     * Background work is one-shot, not periodic. The worker chains another
     * one-shot request only after every source succeeds and the archive gains no article.
     */
    fun schedule(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        // Remove prior cooldown chains and the legacy periodic request from older versions.
        workManager.cancelUniqueWork(PREVIOUS_UNIQUE_WORK_NAME)
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            buildRequest()
        )
    }


    internal fun stopBackgroundRefresh(context: Context) {
        // Called from the refresh executor: cancel both the new chain and any legacy periodic work
        // before releasing the shared lease.
        val workManager = WorkManager.getInstance(context.applicationContext)
        listOf(UNIQUE_WORK_NAME, PREVIOUS_UNIQUE_WORK_NAME, LEGACY_PERIODIC_WORK_NAME).forEach { workName ->
            runCatching { workManager.cancelUniqueWork(workName).result.get() }
        }
    }

    private fun buildRequest(initialDelayMs: Long = 0L) = OneTimeWorkRequestBuilder<NewsRefreshWorker>()
        .apply {
            if (initialDelayMs > 0L) setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
        }
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        )
        .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
        .build()
}
