package com.atlasosint.app

/** Pure policy for deciding what happens after a complete source-collection round. */
internal enum class NewsRefreshDecision {
    CONTINUE_ON_NEXT_INTERVAL,
    RETRY_ON_NEXT_INTERVAL;

    companion object {
        fun decide(
            savedArticleCount: Int,
            succeededSources: Int,
            failedSources: Int,
            totalSources: Int
        ): NewsRefreshDecision {
            require(savedArticleCount >= 0)
            require(succeededSources >= 0 && failedSources >= 0 && totalSources >= 0)
            require(succeededSources + failedSources == totalSources)
            // New articles are archived, but they must never disable future refreshes.
            return when {
                failedSources > 0 || succeededSources == 0 -> RETRY_ON_NEXT_INTERVAL
                succeededSources == totalSources -> CONTINUE_ON_NEXT_INTERVAL
                else -> RETRY_ON_NEXT_INTERVAL
            }
        }

        fun shouldResumePendingForeground(
            succeededSources: Int,
            failedSources: Int,
            totalSources: Int
        ): Boolean {
            require(succeededSources >= 0 && failedSources >= 0 && totalSources >= 0)
            require(succeededSources + failedSources == totalSources)
            return failedSources > 0 || succeededSources == 0
        }
    }
}
