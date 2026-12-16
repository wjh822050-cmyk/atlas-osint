package com.atlasosint.app

import androidx.work.Data
import androidx.work.workDataOf

internal object NewsRefreshWorkerStatus {
    fun forSourceRound(
        decision: NewsRefreshDecision,
        succeededSources: Int,
        failedSources: Int
    ): Data = when (decision) {
        NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES -> workDataOf(
            "refresh_status" to "new_articles_found",
            "succeeded_source_count" to succeededSources,
            "failed_source_count" to failedSources
        )
        NewsRefreshDecision.CONTINUE_IMMEDIATELY -> workDataOf(
            "refresh_status" to "no_new_articles_continue",
            "succeeded_source_count" to succeededSources,
            "failed_source_count" to 0
        )
        NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE -> workDataOf(
            "refresh_status" to "partial_source_failure",
            "succeeded_source_count" to succeededSources,
            "failed_source_count" to failedSources
        )
    }

    fun forFailure(error: Throwable): Data = workDataOf(
        "refresh_status" to "error",
        "error_message" to (error.message ?: error.javaClass.simpleName).take(MAX_ERROR_LENGTH)
    )

    private const val MAX_ERROR_LENGTH = 500
}
