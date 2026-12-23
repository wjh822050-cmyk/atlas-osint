package com.atlasosint.app

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.Executors

class FeedRefreshJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        executor.execute {
            try {
                FeedRepository.refresh(applicationContext)
                PresidentialFeedRepository.refresh(applicationContext)
                RandFeedRepository.refresh(applicationContext)
                ObserverFeedRepository.refresh(applicationContext)
                IswFeedRepository.refresh(applicationContext)
                NtdFeedRepository.refresh(applicationContext)
                ReutersFeedRepository.refresh(applicationContext)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object { const val JOB_ID = 822050 }
}
