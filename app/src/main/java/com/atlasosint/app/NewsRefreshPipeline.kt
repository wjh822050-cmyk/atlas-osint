package com.atlasosint.app

import java.io.IOException
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.CompletionService
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import javax.net.ssl.HttpsURLConnection

/**
 * One feed-collection and archive pipeline shared by foreground and WorkManager refreshes.
 * Callers supply lifecycle hooks; source parsing and persistence policy stay identical.
 */
internal data class NewsFeedArticle(
    val title: String,
    val link: String,
    val publishedAt: String,
    val summary: String = "",
    val content: String = "",
    val publisher: String = "",
    val contentCoverage: ArticleContentCoverage = ArticleContentCoverage.UNKNOWN,
    val identity: String = ""
)

internal data class NewsFeedRound(
    val articles: List<NewsFeedArticle>,
    val succeededSources: Int,
    val failedSources: Int,
    val totalSources: Int
)


internal fun generatedSectionFeedArticle(
    title: String,
    link: String,
    publishedAt: String,
    summary: String,
    publisher: String
): NewsFeedArticle = NewsFeedArticle(
    title = title,
    link = link,
    publishedAt = publishedAt,
    summary = summary,
    content = summary,
    publisher = publisher,
    contentCoverage = ArticleContentCoverage.SUMMARY_ONLY
)

internal object NewsRefreshPipeline {
    private const val CLASSIFICATION_VERSION = 11
    private const val MAX_RECLASSIFICATION_BATCH = 50
    private const val MAX_ARTICLE_PAGE_FETCHES_PER_REFRESH = 3
    private const val CONTENT_FETCH_RETRY_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val LINK_RECHECK_INTERVAL_MS = 7 * 24 * 60 * 60 * 1000L

    fun collectFeeds(
        executor: ExecutorService,
        sources: List<NewsSource> = NewsSourceCatalog.all,
        sourceFetcher: ((NewsSource) -> List<NewsFeedArticle>)? = null,
        ensureActive: () -> Unit = {},
        onConnectionsOpened: (HttpsURLConnection) -> Unit = {},
        onConnectionsClosed: (HttpsURLConnection) -> Unit = {},
        onTasksSubmitted: (Collection<Future<List<NewsFeedArticle>>>) -> Unit = {},
        onTasksFinished: (Collection<Future<List<NewsFeedArticle>>>) -> Unit = {},
        onSourceCompleted: (List<NewsFeedArticle>) -> Unit = {}
    ): NewsFeedRound {
        val completion: CompletionService<List<NewsFeedArticle>> =
            ExecutorCompletionService(executor)
        val tasks = mutableListOf<Future<List<NewsFeedArticle>>>()
        try {
            sources.forEach { source ->
                tasks += completion.submit {
                    ensureActive()
                    sourceFetcher?.invoke(source)
                        ?: fetchSource(source, ensureActive, onConnectionsOpened, onConnectionsClosed)
                }
            }
            onTasksSubmitted(tasks)
            val articles = mutableListOf<NewsFeedArticle>()
            var succeeded = 0
            var failed = 0
            repeat(sources.size) {
                ensureActive()
                val sourceArticles = try {
                    completion.take().get().distinctBy { it.link }
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw interrupted
                } catch (cancelled: java.util.concurrent.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed++
                    return@repeat
                }
                articles += sourceArticles
                succeeded++
                ensureActive()
                // Persistence/progress callback failures are pipeline failures, not feed failures.
                onSourceCompleted(sourceArticles)
            }
            if (succeeded == 0) {
                throw IOException("所有配置的新闻来源均采集失败（$failed/${sources.size}）")
            }
            return NewsFeedRound(articles.distinctBy { it.link }, succeeded, failed, sources.size)
        } catch (error: Exception) {
            tasks.forEach { it.cancel(true) }
            throw error
        } finally {
            onTasksFinished(tasks)
        }
    }

    fun saveNewArticles(
        db: NewsArchiveDbHelper,
        articles: List<NewsFeedArticle>,
        shouldContinue: () -> Boolean = { true }
    ): Int {
        if (!shouldContinue()) return 0
        val knownLinks = db.getKnownArticleLinks(articles.map { it.link })
        val candidates = articles.distinctBy { it.link }.filterNot { it.link in knownLinks }
        if (candidates.isEmpty() || !shouldContinue()) return 0
        val knownCategories = db.getCategoryCounts().keys
        val archived = candidates.map { article ->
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
                contentCoverage = article.contentCoverage,
                identity = article.identity
            )
        }
        return if (shouldContinue()) db.saveArticles(archived) else 0
    }

    fun enrichPendingArticleBodies(
        db: NewsArchiveDbHelper,
        executor: ExecutorService,
        shouldContinue: () -> Boolean = { true },
        onTasksSubmitted: (Collection<Future<*>>) -> Unit = {},
        onTasksFinished: (Collection<Future<*>>) -> Unit = {}
    ) {
        if (!shouldContinue()) return
        val now = System.currentTimeMillis()
        val retryBefore = now - CONTENT_FETCH_RETRY_INTERVAL_MS
        val linkRecheckBefore = now - LINK_RECHECK_INTERVAL_MS
        val pending = db.getArticlesNeedingContentFetch(
            MAX_ARTICLE_PAGE_FETCHES_PER_REFRESH, retryBefore, linkRecheckBefore
        )
        if (pending.isEmpty() || !shouldContinue()) return
        val tasks = pending.map { article ->
            Callable {
                if (!shouldContinue()) return@Callable article.link to null
                val shouldFetchBody = article.linkStatus != ArticleLinkStatus.UNAVAILABLE &&
                    article.contentCoverage != ArticleContentCoverage.WEBPAGE_FULL_TEXT &&
                    article.contentFetchAttemptedAt < retryBefore
                if (shouldFetchBody) db.markContentFetchAttempted(article.link)
                val result = ArticlePageFetcher().fetchDetailed(article.link, extractBody = shouldFetchBody)
                db.recordArticleLinkCheck(article.link, result.status)
                article.link to result.content
            }
        }
        val futures = mutableListOf<Future<Pair<String, String?>>>()
        try {
            tasks.forEach { task ->
                if (!shouldContinue()) throw InterruptedException("正文补全已取消")
                futures += executor.submit(task)
            }
            onTasksSubmitted(futures)
            futures.forEach { future ->
                if (!shouldContinue()) throw InterruptedException("正文补全已取消")
                val (link, body) = future.get()
                if (!body.isNullOrBlank() && shouldContinue()) db.updateArticleContent(link, body)
            }
        } catch (error: Exception) {
            futures.forEach { it.cancel(true) }
            throw error
        } finally {
            onTasksFinished(futures)
        }
    }

    fun reclassifyArchive(
        db: NewsArchiveDbHelper,
        shouldContinue: () -> Boolean = { true }
    ) {
        while (shouldContinue()) {
            val batch = db.getArticlesForReclassification(
                MAX_RECLASSIFICATION_BATCH, CLASSIFICATION_VERSION
            )
            if (batch.isEmpty()) break
            val categories = db.getCategoryCounts().keys
            val updated = batch.mapNotNull { article ->
                if (!shouldContinue()) null else article.copy(
                    categories = NewsClassifier.classifyArticle(
                        article.title, article.summary, categories, article.content
                    ),
                    classificationVersion = CLASSIFICATION_VERSION
                )
            }
            if (updated.isEmpty()) break
            db.saveArticles(updated)
            if (updated.size < batch.size) break
        }
    }

    private fun fetchSource(
        source: NewsSource,
        ensureActive: () -> Unit,
        onOpened: (HttpsURLConnection) -> Unit,
        onClosed: (HttpsURLConnection) -> Unit
    ): List<NewsFeedArticle> = when (source) {
        is NewsSource.Rss -> fetchRss(source.feed, ensureActive, onOpened, onClosed)
        is NewsSource.ChosunSection -> fetchChosun(source.section, ensureActive, onOpened, onClosed)
        is NewsSource.GeneratedSection -> fetchGenerated(source.section, ensureActive, onOpened, onClosed)
    }

    private fun fetchRss(
        feed: NewsRssFeed,
        ensureActive: () -> Unit,
        onOpened: (HttpsURLConnection) -> Unit,
        onClosed: (HttpsURLConnection) -> Unit
    ): List<NewsFeedArticle> {
        val connection = (URL(feed.url).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.1")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        onOpened(connection)
        try {
            ensureActive()
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${feed.sourceName} RSS 返回 HTTP $code")
            return connection.inputStream.use { input ->
                NewsRssArticleParser.parse(input, feed).map { parsed ->
                    NewsFeedArticle(
                        title = parsed.title,
                        link = parsed.link,
                        publishedAt = parsed.publishedAt,
                        summary = parsed.summary,
                        content = parsed.content,
                        publisher = parsed.publisher,
                        contentCoverage = parsed.contentCoverage,
                        identity = parsed.identity
                    )
                }
            }
        } finally {
            onClosed(connection)
            connection.disconnect()
        }
    }

    private fun fetchChosun(
        source: ChosunSectionSource,
        ensureActive: () -> Unit,
        onOpened: (HttpsURLConnection) -> Unit,
        onClosed: (HttpsURLConnection) -> Unit
    ): List<NewsFeedArticle> {
        val connection = openSectionConnection(source.listingUrl, onOpened)
        try {
            ensureActive()
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("朝鲜日报中文网 ${source.sectionName} 页面 HTTP $code")
            return connection.inputStream.use { input ->
                ChosunChineseSectionFeeds.parse(input, source.listingUrl, source.sectionName)
            }.map { article ->
                NewsFeedArticle(
                    article.title, article.link, article.publishedAt, article.summary,
                    article.summary, article.publisher,
                    ArticleContentCoverage.SUMMARY_ONLY
                )
            }.also {
                if (it.isEmpty()) throw IOException("朝鲜日报中文网 ${source.sectionName} 栏目没有有效文章")
            }
        } finally {
            onClosed(connection)
            connection.disconnect()
        }
    }

    private fun fetchGenerated(
        source: GeneratedNewsSectionSource,
        ensureActive: () -> Unit,
        onOpened: (HttpsURLConnection) -> Unit,
        onClosed: (HttpsURLConnection) -> Unit
    ): List<NewsFeedArticle> {
        val connection = openSectionConnection(source.listingUrl, onOpened)
        try {
            ensureActive()
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${source.publisher} 栏目页面 HTTP $code")
            return connection.inputStream.use { input ->
                GeneratedNewsSectionFeeds.parse(input, source.listingUrl, source)
            }.map { article ->
                generatedSectionFeedArticle(
                    article.title, article.link, article.publishedAt, article.summary, article.publisher
                )
            }.also {
                if (it.isEmpty()) throw IOException("${source.publisher} 页面没有解析到有效文章")
            }
        } finally {
            onClosed(connection)
            connection.disconnect()
        }
    }

    private fun openSectionConnection(
        url: String,
        onOpened: (HttpsURLConnection) -> Unit
    ): HttpsURLConnection =
        (URL(url).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.1")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            onOpened(this)
        }
}
