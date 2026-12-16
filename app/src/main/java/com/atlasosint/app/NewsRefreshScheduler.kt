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
    internal const val EMPTY_ROUND_COOLDOWN_MS = 5 * 60 * 1000L
    private const val UNIQUE_WORK_NAME = "atlas-news-background-refresh-v2"
    private const val LEGACY_PERIODIC_WORK_NAME = "atlas-news-background-refresh"

    /**
     * Background work is one-shot, not periodic. The worker chains another
     * one-shot request only after every source succeeds and the archive gains no article.
     */
    fun schedule(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        // Remove the previous 15-minute periodic request installed by older app versions.
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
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
            buildRequest(initialDelayMs = EMPTY_ROUND_COOLDOWN_MS)
        )
    }

    internal fun stopBackgroundRefresh(context: Context) {
        // Called from the refresh executor: cancel both the new chain and any legacy periodic work
        // before releasing the shared lease.
        val workManager = WorkManager.getInstance(context.applicationContext)
        listOf(UNIQUE_WORK_NAME, LEGACY_PERIODIC_WORK_NAME).forEach { workName ->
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
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
}
