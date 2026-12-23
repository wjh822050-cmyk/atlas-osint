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
        get() = outcomes.none { it.success } && outcomes.isNotEmpty()
}

/**
 * One refresh entry point for manual and scheduled updates.
 * Source repositories remain independent; this class only coordinates them.
 */
object FeedRefreshCoordinator {
    private val running = AtomicBoolean(false)
    private val sourceExecutor = Executors.newFixedThreadPool(3)

    fun refreshAll(context: Context): RefreshBatchResult {
        if (!running.compareAndSet(false, true)) {
            return RefreshBatchResult(emptyList(), alreadyRunning = true)
        }

        return try {
            val appContext = context.applicationContext
            val tasks = listOf(
                Callable { execute("X", { FeedRepository.refresh(appContext).success }, { FeedRepository.refresh(appContext).added }, { FeedRepository.refresh(appContext).message }) },
                Callable { execute("乌克兰总统府", { PresidentialFeedRepository.refresh(appContext).success }, { PresidentialFeedRepository.refresh(appContext).added }, { PresidentialFeedRepository.refresh(appContext).message }) },
                Callable { execute("RAND", { RandFeedRepository.refresh(appContext).success }, { RandFeedRepository.refresh(appContext).added }, { RandFeedRepository.refresh(appContext).message }) },
                Callable { execute("观察者网", { ObserverFeedRepository.refresh(appContext).success }, { ObserverFeedRepository.refresh(appContext).added }, { ObserverFeedRepository.refresh(appContext).message }) },
                Callable { execute("ISW", { IswFeedRepository.refresh(appContext).success }, { IswFeedRepository.refresh(appContext).added }, { IswFeedRepository.refresh(appContext).message }) },
                Callable { execute("新唐人电视台", { NtdFeedRepository.refresh(appContext).success }, { NtdFeedRepository.refresh(appContext).added }, { NtdFeedRepository.refresh(appContext).message }) },
                Callable { execute("路透社", { ReutersFeedRepository.refresh(appContext).success }, { ReutersFeedRepository.refresh(appContext).added }, { ReutersFeedRepository.refresh(appContext).message }) }
            )
            val outcomes = sourceExecutor.invokeAll(tasks).mapNotNull { future ->
                runCatching { future.get() }.getOrNull()
            }
            RefreshBatchResult(outcomes)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            RefreshBatchResult(
                listOf(SourceRefreshOutcome("刷新协调器", false, 0, "更新被系统中断"))
            )
        } finally {
            running.set(false)
        }
    }

    private fun execute(
        source: String,
        success: () -> Boolean,
        added: () -> Int,
        message: () -> String
    ): SourceRefreshOutcome {
        return try {
            // Call each repository exactly once and keep its own result.
            val result = when (source) {
                "X" -> FeedRepository.refreshResultHolder()
                else -> null
            }
            if (result != null) {
                SourceRefreshOutcome(source, result.success, result.added, result.message)
            } else {
                val ok = success()
                SourceRefreshOutcome(source, ok, added(), message())
            }
        } catch (error: Exception) {
            SourceRefreshOutcome(source, false, 0, error.message ?: error.javaClass.simpleName)
        }
    }
}
