package com.atlasosint.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background archive maintenance only.
 * All external news sources and network collection have been cleared.
 */
class NewsRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = NewsArchiveDbHelper(applicationContext)
        try {
            while (true) {
                val batch = db.getArticlesForReclassification(50, CLASSIFICATION_VERSION)
                if (batch.isEmpty()) break
                val categories = db.getCategoryCounts().keys
                db.saveArticles(batch.map { article ->
                    article.copy(
                        categories = NewsClassifier.classifyArticle(
                            article.title, article.summary, categories, article.content
                        ),
                        classificationVersion = CLASSIFICATION_VERSION
                    )
                })
            }
            Result.success()
        } catch (_: Exception) {
            Result.failure()
        } finally {
            db.close()
        }
    }

    companion object {
        private const val CLASSIFICATION_VERSION = 11
    }
}
