package com.atlasosint.app

/** Shared policy for foreground and background collection rounds. */
internal enum class NewsRefreshDecision {
    STOP_AFTER_NEW_ARTICLES,
    CONTINUE_IMMEDIATELY,
    RETRY_AFTER_SOURCE_FAILURE;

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

            return when {
                // A genuinely inserted article ends the automatic collection chain.
                savedArticleCount > 0 -> STOP_AFTER_NEW_ARTICLES
                // A failed source is unknown data, not proof that no news exists.
                failedSources > 0 || succeededSources == 0 -> RETRY_AFTER_SOURCE_FAILURE
                // Only a fully successful, empty round can immediately continue.
                succeededSources == totalSources -> CONTINUE_IMMEDIATELY
                else -> RETRY_AFTER_SOURCE_FAILURE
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
