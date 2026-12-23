package com.atlasosint.app

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

class FeedRefreshJobService : JobService() {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile private var runningTask: Future<*>? = null

    override fun onStartJob(params: JobParameters): Boolean {
        synchronized(this) {
            if (runningTask?.isDone == false) return false
            runningTask = executor.submit {
                val result = FeedRefreshCoordinator.refreshAll(applicationContext)
                if (!Thread.currentThread().isInterrupted) {
                    jobFinished(params, result.shouldRetry)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        synchronized(this) {
            runningTask?.cancel(true)
            runningTask = null
        }
        return true
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val JOB_ID = 822050
        const val LEGACY_JOB_COUNT = 7
    }
}
