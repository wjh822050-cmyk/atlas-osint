package com.atlasosint.app

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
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
        // A foreground refresh owns the shared lease. Retry this worker rather
        // than silently marking the background round complete and losing it.
        val gateToken = NewsRefreshGate.tryAcquire() ?: return@withContext Result.retry()
        var resumePending = true
        val feedExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_FEEDS)
        val articlePageExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_ARTICLE_PAGES)
        val activeConnections = ConcurrentHashMap.newKeySet<HttpsURLConnection>()
        try {
            val db = NewsArchiveDbHelper.getInstance(applicationContext)
            val active = { !isStopped && !Thread.currentThread().isInterrupted }
            var insertedCount = 0
            val round = runCancellableRefresh {
                NewsRefreshPipeline.collectFeeds(
                    executor = feedExecutor,
                    ensureActive = {
                        if (!active()) throw InterruptedException("后台新闻采集已取消")
                    },
                    onConnectionsOpened = { activeConnections.add(it) },
                    onConnectionsClosed = { activeConnections.remove(it) },
                    onSourceCompleted = { sourceArticles ->
                        if (!active()) throw InterruptedException("后台新闻采集已取消")
                        insertedCount += NewsRefreshPipeline.saveNewArticles(db, sourceArticles, active)
                    }
                )
            }

            // The count is accumulated from actual inserts after each source finishes.
            // Already archived links and duplicates from later sources do not count again.
            // Include discoveries persisted by a foreground round that was cancelled
            // during onStop; otherwise those rows would look old on this worker retry.
            insertedCount = db.getPendingNewArticleCount()
            val decision = NewsRefreshDecision.decide(
                insertedCount,
                round.succeededSources,
                round.failedSources,
                round.totalSources
            )
            resumePending = decision == NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE

            // Archive enrichment is maintenance, not part of the new-news decision.
            try {
                runCancellableRefresh {
                    NewsRefreshPipeline.enrichPendingArticleBodies(db, articlePageExecutor, active)
                    NewsRefreshPipeline.reclassifyArchive(db, active)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Post-refresh archive maintenance failed", error)
            }

            when (decision) {
                NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES -> {
                    db.clearPendingNewArticleCount()
                    Log.i(TAG, "Saved $insertedCount new articles; automatic background collection stopped")
                    Result.success(
                        NewsRefreshWorkerStatus.forSourceRound(
                            decision, round.succeededSources, round.failedSources
                        )
                    )
                }
                NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE -> {
                    Log.w(TAG, "Partial background refresh: ${round.failedSources} sources failed")
                    Result.retry()
                }
                NewsRefreshDecision.CONTINUE_IMMEDIATELY -> {
                    db.clearPendingNewArticleCount()
                    NewsRefreshScheduler.scheduleNextRound(applicationContext)
                    Result.success(
                        NewsRefreshWorkerStatus.forSourceRound(
                            decision, round.succeededSources, round.failedSources
                        )
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Background news refresh failed; WorkManager will retry with backoff", error)
            Result.retry()
        } finally {
            NewsRefreshWorkerCleanup.close(
                activeConnections, feedExecutor, articlePageExecutor
            )
            // The archive helper is process-wide and shared with the foreground Activity.
            // Do not close it here: the Activity may still be using the same database.
            NewsRefreshGate.release(gateToken, resumePending = resumePending)
        }
    }

    companion object {
        private const val TAG = "NewsRefreshWorker"
        private const val MAX_PARALLEL_FEEDS = 6
        private const val MAX_PARALLEL_ARTICLE_PAGES = 3
    }
}

/** Shared cancellation and cleanup seams, kept small so worker lifecycle behavior is testable. */
internal suspend fun <T> runCancellableRefresh(block: () -> T): T =
    runInterruptible(block = block)

internal object NewsRefreshWorkerCleanup {
    fun close(
        activeConnections: Collection<HttpsURLConnection>,
        feedExecutor: java.util.concurrent.ExecutorService,
        articlePageExecutor: java.util.concurrent.ExecutorService
    ) {
        activeConnections.forEach { runCatching { it.disconnect() } }
        feedExecutor.shutdownNow()
        articlePageExecutor.shutdownNow()
    }
}
