package com.atlasosint.app

import android.content.Context
import androidx.work.BackoffPolicy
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
    private const val PREFS_NAME = "atlas_news_refresh_state"
    private const val KEY_AUTO_REFRESH_STOPPED = "auto_refresh_stopped"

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
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_REFRESH_STOPPED, false)
            .apply()
        schedule(context)
    }

    fun isAutoRefreshStopped(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_REFRESH_STOPPED, false)

    /** Stop future rounds after at least one genuinely new article is saved. */
    fun markAutoRefreshStopped(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_REFRESH_STOPPED, true)
            .apply()
    }

    fun stopBackgroundRefresh(context: Context) {
        markAutoRefreshStopped(context)
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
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
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()

    internal const val REFRESH_INTERVAL_MINUTES = 15L
    internal const val REFRESH_INTERVAL_MILLIS = REFRESH_INTERVAL_MINUTES * 60 * 1000L
    private const val REFRESH_FLEX_MINUTES = 5L
}
