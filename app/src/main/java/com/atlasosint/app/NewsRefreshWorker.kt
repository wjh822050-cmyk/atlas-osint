package com.atlasosint.app

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background RSS refresh. WorkManager runs this only when a network is available.
 * The same local rule classifier is used as the foreground app.
 */
class NewsRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val gateToken = NewsRefreshGate.tryAcquire() ?: return@withContext Result.success()
        var archiveDb: NewsArchiveDbHelper? = null
        var roundCompleted = false
        try {
            val db = NewsArchiveDbHelper(applicationContext)
            archiveDb = db
            val round = fetchFeed()
            val articles = round.articles
            val knownLinks = db.getKnownArticleLinks(articles.map { it.link })
            val knownCategories = db.getCategoryCounts().keys
            val newArticles = articles.distinctBy { it.link }.filterNot { it.link in knownLinks }
            val classified = newArticles.map { article ->
                ArchivedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    categories = NewsClassifier.classifyArticle(
                        article.title, article.summary, knownCategories, article.content
                    ),
                    classificationVersion = CLASSIFICATION_VERSION,
                    content = article.content,
                    publisher = article.publisher,
                    contentCoverage = article.contentCoverage
                )
            }
            val insertedCount = if (classified.isNotEmpty()) db.saveArticles(classified) else 0
            enrichPendingArticleBodies(db)

            // Keep existing saved reports on the current deterministic rules as well.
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
            val decision = NewsRefreshDecision.decide(
                insertedCount, round.succeededSources, round.failedSources, round.succeededSources + round.failedSources
            )
            val resumePending = NewsRefreshDecision.shouldResumePendingForeground(
                round.succeededSources, round.failedSources, round.succeededSources + round.failedSources
            )
            if (resumePending) {
                Log.w(TAG, "Partial background refresh: " + round.failedSources + " sources failed; pending foreground refresh will run")
            }
            roundCompleted = !resumePending
            val output = when (decision) {
                NewsRefreshDecision.RETRY_ON_NEXT_INTERVAL -> workDataOf(
                    "refresh_status" to "partial_source_failure",
                    "succeeded_source_count" to round.succeededSources,
                    "failed_source_count" to round.failedSources
                )
                NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL -> workDataOf(
                    "refresh_status" to "complete",
                    "succeeded_source_count" to round.succeededSources,
                    "failed_source_count" to 0
                )
            }
            Result.success(output)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Keep the fixed periodic cadence; do not create a rapid retry loop on source outages.
            Log.e(TAG, "Background news refresh failed; waiting for the next periodic window", error)
            Result.success(workDataOf(
                "refresh_status" to "error",
                "error_message" to (error.message ?: error.javaClass.simpleName).take(500)
            ))
        } finally {
            archiveDb?.close()
            // Resume a waiting foreground launch only when this worker did not finish a round.
            NewsRefreshGate.release(gateToken, resumePending = !roundCompleted)
        }
    }

    private suspend fun enrichPendingArticleBodies(db: NewsArchiveDbHelper) = coroutineScope {
        val now = System.currentTimeMillis()
        val retryBefore = now - CONTENT_FETCH_RETRY_INTERVAL_MS
        val linkRecheckBefore = now - LINK_RECHECK_INTERVAL_MS
        val pending = db.getArticlesNeedingContentFetch(
            MAX_ARTICLE_PAGE_FETCHES_PER_REFRESH,
            retryBefore,
            linkRecheckBefore
        )
        if (pending.isEmpty()) return@coroutineScope
        val semaphore = Semaphore(3)
        val results = pending.map { article ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val shouldFetchBody = article.linkStatus != ArticleLinkStatus.UNAVAILABLE &&
                        article.contentCoverage != ArticleContentCoverage.WEBPAGE_FULL_TEXT &&
                        article.contentFetchAttemptedAt < retryBefore
                    if (shouldFetchBody) db.markContentFetchAttempted(article.link)
                    val result = ArticlePageFetcher().fetchDetailed(article.link, extractBody = shouldFetchBody)
                    db.recordArticleLinkCheck(article.link, result.status)
                    article.link to result.content
                }
            }
        }.awaitAll()
        results.forEach { (link, content) ->
            if (!content.isNullOrBlank()) db.updateArticleContent(link, content)
        }
    }

    private data class FeedRound(
        val articles: List<FeedArticle>,
        val succeededSources: Int,
        val failedSources: Int
    )

    private suspend fun fetchFeed(): FeedRound = coroutineScope {
        val sources = NewsSourceCatalog.all
        val semaphore = Semaphore(6)
        val results = sources.map { source ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    try {
                        fetchNewsSource(source) to null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        emptyList<FeedArticle>() to error
                    }
                }
            }
        }.awaitAll()

        val combined = results.flatMap { it.first }
        val failedFeeds = results.count { it.second != null }
        val succeededFeeds = sources.size - failedFeeds
        if (succeededFeeds == 0) {
            throw IOException("All configured news sources failed: $failedFeeds/${sources.size}")
        }
        FeedRound(combined.distinctBy { it.link }, succeededFeeds, failedFeeds)
    }

    private fun fetchNewsSource(source: NewsSource): List<FeedArticle> = when (source) {
        is NewsSource.Rss -> fetchSingleFeed(source.feed)
        is NewsSource.ChosunSection -> fetchChosunSection(source.section)
        is NewsSource.GeneratedSection -> fetchGeneratedSection(source.section)
    }

    private fun fetchChosunSection(source: ChosunSectionSource): List<FeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.1")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("朝鲜日报中文网 ${source.sectionName} 页面 HTTP $code")
            }
            val articles = connection.inputStream.use { input ->
                ChosunChineseSectionFeeds.parse(input, source.listingUrl, source.sectionName)
            }.map { article ->
                FeedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    content = article.summary,
                    publisher = article.publisher
                )
            }
            if (articles.isEmpty()) {
                throw IOException("朝鲜日报中文网 ${source.sectionName} 栏目没有有效文章")
            }
            return articles
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchGeneratedSection(source: GeneratedNewsSectionSource): List<FeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.1")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${source.publisher} 栏目页面 HTTP $code")
            val articles = connection.inputStream.use { input ->
                GeneratedNewsSectionFeeds.parse(input, source.listingUrl, source)
            }.map { article ->
                FeedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    content = article.summary,
                    publisher = article.publisher
                )
            }
            if (articles.isEmpty()) throw IOException("${source.publisher} 页面没有解析到有效文章")
            return articles
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchSingleFeed(feed: NewsRssFeed): List<FeedArticle> {
        val connection = (URL(feed.url).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.1")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${feed.sourceName} RSS HTTP $code")
            return connection.inputStream.use { parseFeed(it, feed) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFeed(input: java.io.InputStream, feed: NewsRssFeed): List<FeedArticle> =
        NewsRssArticleParser.parse(input, feed).map { parsed ->
            FeedArticle(
                title = parsed.title,
                link = parsed.link,
                publishedAt = parsed.publishedAt,
                summary = parsed.summary,
                content = parsed.content,
                publisher = parsed.publisher,
                contentCoverage = parsed.contentCoverage
            )
        }

    private data class FeedArticle(
        val title: String,
        val link: String,
        val publishedAt: String,
        val summary: String,
        val content: String,
        val publisher: String,
        val contentCoverage: ArticleContentCoverage = ArticleContentCoverage.SUMMARY_ONLY
    )

    companion object {
        private const val TAG = "NewsRefreshWorker"
        private const val CLASSIFICATION_VERSION = 11
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_CONTENT_LENGTH = 100_000
        private const val MAX_ARTICLE_PAGE_FETCHES_PER_REFRESH = 3
        private const val CONTENT_FETCH_RETRY_INTERVAL_MS = 24 * 60 * 60 * 1000L
        private const val LINK_RECHECK_INTERVAL_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
