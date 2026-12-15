package com.atlasosint.app

import androidx.work.Data
import androidx.work.workDataOf

internal object NewsRefreshWorkerStatus {
    fun forSourceRound(
        decision: NewsRefreshDecision,
        succeededSources: Int,
        failedSources: Int
    ): Data = when (decision) {
        NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL -> workDataOf(
            "refresh_status" to "partial_source_failure",
            "succeeded_source_count" to succeededSources,
            "failed_source_count" to failedSources
        )
        NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL -> workDataOf(
            "refresh_status" to "complete",
            "succeeded_source_count" to succeededSources,
            "failed_source_count" to 0
        )
    }

    fun forFailure(error: Throwable): Data = workDataOf(
        "refresh_status" to "error",
        "error_message" to (error.message ?: error.javaClass.simpleName).take(MAX_ERROR_LENGTH)
    )

    private const val MAX_ERROR_LENGTH = 500
}
