package com.atlasosint.app

/** Pure policy for deciding what happens after a complete source-collection round. */
internal enum class NewsRefreshDecision {
    STOP_AFTER_NEW_ARTICLES,
    RETRY_AFTER_NO_NEW_ARTICLES,
    RETRY_AFTER_SOURCE_FAILURE;

    fun shouldContinueForegroundRefresh(): Boolean =
        this == RETRY_AFTER_NO_NEW_ARTICLES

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
                savedArticleCount > 0 -> STOP_AFTER_NEW_ARTICLES
                failedSources > 0 || succeededSources == 0 -> RETRY_AFTER_SOURCE_FAILURE
                succeededSources == totalSources -> RETRY_AFTER_NO_NEW_ARTICLES
                else -> RETRY_AFTER_SOURCE_FAILURE
            }
        }
    }
}
