package com.atlasosint.app

import android.content.Context
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class SourceRefreshOutcome(
    val source: String,
    val success: Boolean,
    val added: Int,
    val message: String
)

data class RefreshBatchResult(
    val outcomes: List<SourceRefreshOutcome>,
    val alreadyRunning: Boolean = false
) {
    val shouldRetry: Boolean
        get() = outcomes.isNotEmpty() && outcomes.none { it.success }
}

/** Coordinates manual refreshes without changing source definitions. */
object FeedRefreshCoordinator {
    private val running = AtomicBoolean(false)
    // All seven independent source collectors run concurrently to minimize total refresh time.
    private val sourceExecutor = Executors.newFixedThreadPool(7)

    fun refreshAll(context: Context): RefreshBatchResult {
        if (!running.compareAndSet(false, true)) {
            return RefreshBatchResult(emptyList(), alreadyRunning = true)
        }

        return try {
            val appContext = context.applicationContext
            val tasks = listOf(
                task("X", { FeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("乌克兰总统府", { PresidentialFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("RAND", { RandFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("观察者网", { ObserverFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("ISW", { IswFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("新唐人电视台", { NtdFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message }),
                task("路透社", { ReutersFeedRepository.refresh(appContext) }, { it.success }, { it.added }, { it.message })
            )
            val outcomes = sourceExecutor.invokeAll(tasks).mapNotNull { future ->
                runCatching { future.get() }.getOrNull()
            }
            RefreshBatchResult(outcomes)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            RefreshBatchResult(listOf(SourceRefreshOutcome("刷新协调器", false, 0, "更新被系统中断")))
        } finally {
            running.set(false)
        }
    }

    private fun <T> task(
        source: String,
        action: () -> T,
        success: (T) -> Boolean,
        added: (T) -> Int,
        message: (T) -> String
    ): Callable<SourceRefreshOutcome> = Callable {
        try {
            val result = action()
            SourceRefreshOutcome(source, success(result), added(result), message(result))
        } catch (error: Exception) {
            SourceRefreshOutcome(source, false, 0, error.message ?: error.javaClass.simpleName)
        }
    }
}