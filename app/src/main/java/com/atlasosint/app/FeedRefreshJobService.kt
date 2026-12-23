package com.atlasosint.app

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.Executors

class FeedRefreshJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        val sourceId = params.extras.getInt(EXTRA_SOURCE_ID, -1)
        if (sourceId !in SOURCE_IDS) return false
        executor.execute {
            val retry = runCatching {
                when (sourceId) {
                    SOURCE_X -> FeedRepository.refresh(applicationContext).success
                    SOURCE_PRESIDENCY -> PresidentialFeedRepository.refresh(applicationContext).success
                    SOURCE_RAND -> RandFeedRepository.refresh(applicationContext).success
                    SOURCE_OBSERVER -> ObserverFeedRepository.refresh(applicationContext).success
                    SOURCE_ISW -> IswFeedRepository.refresh(applicationContext).success
                    SOURCE_NTD -> NtdFeedRepository.refresh(applicationContext).success
                    SOURCE_REUTERS -> ReutersFeedRepository.refresh(applicationContext).success
                    else -> false
                }.not()
            }.getOrDefault(true)
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        const val JOB_ID_BASE = 822050
        const val EXTRA_SOURCE_ID = "atlas_source_id"
        const val SOURCE_X = 0
        const val SOURCE_PRESIDENCY = 1
        const val SOURCE_RAND = 2
        const val SOURCE_OBSERVER = 3
        const val SOURCE_ISW = 4
        const val SOURCE_NTD = 5
        const val SOURCE_REUTERS = 6
        val SOURCE_IDS = SOURCE_X..SOURCE_REUTERS
    }
}
