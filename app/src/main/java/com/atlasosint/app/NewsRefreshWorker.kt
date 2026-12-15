package com.atlasosint.app

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * WorkManager entry point for the same feed collection and archive pipeline
 * used by the foreground Activity.
 */
class NewsRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val gateToken = NewsRefreshGate.tryAcquire() ?: return@withContext Result.success()
        var roundCompleted = false
        val feedExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_FEEDS)
        val articlePageExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_ARTICLE_PAGES)
        try {
            val db = NewsArchiveDbHelper.getInstance(applicationContext)
            val round = runInterruptible {
                NewsRefreshPipeline.collectFeeds(feedExecutor)
            }
            val insertedCount = NewsRefreshPipeline.saveNewArticles(db, round.articles)
            NewsRefreshPipeline.enrichPendingArticleBodies(db, articlePageExecutor)
            NewsRefreshPipeline.reclassifyArchive(db)

            val decision = NewsRefreshDecision.decide(
                insertedCount,
                round.succeededSources,
                round.failedSources,
                round.totalSources
            )
            val resumePending = NewsRefreshDecision.shouldResumePendingForeground(
                round.succeededSources,
                round.failedSources,
                round.totalSources
            )
            if (resumePending) {
                Log.w(
                    TAG,
                    "Partial background refresh: ${round.failedSources} sources failed; pending foreground refresh will run"
                )
            }
            roundCompleted = !resumePending
            Result.success(
                NewsRefreshWorkerStatus.forSourceRound(
                    decision, round.succeededSources, round.failedSources
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Keep the periodic cadence; avoid a rapid retry loop during source outages.
            Log.e(TAG, "Background news refresh failed; waiting for the next periodic window", error)
            Result.success(NewsRefreshWorkerStatus.forFailure(error))
        } finally {
            feedExecutor.shutdownNow()
            articlePageExecutor.shutdownNow()
            // The archive helper is process-wide and shared with the foreground Activity.
            // Do not close it here: the Activity may still be using the same database.
            NewsRefreshGate.release(gateToken, resumePending = !roundCompleted)
        }
    }

    companion object {
        private const val TAG = "NewsRefreshWorker"
        private const val MAX_PARALLEL_FEEDS = 6
        private const val MAX_PARALLEL_ARTICLE_PAGES = 3
    }
}
