package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class NewsRefreshPipelineCollectionTest {

    @Test
    fun foregroundAndWorkerCollectorShareSourceCountsAndDeduplication() {
        val executor = Executors.newFixedThreadPool(2)
        val source = NewsSource.Rss(NewsRssFeed("https://example.com/rss", "Example", "example.com"))
        val article = NewsFeedArticle(
            title = "Example headline",
            link = "https://example.com/article/1",
            publishedAt = "2026-12-15T10:00:00Z",
            summary = "Example summary",
            publisher = "Example"
        )
        var registered = 0
        var removed = 0
        try {
            val round = NewsRefreshPipeline.collectFeeds(
                executor = executor,
                sources = listOf(source, source),
                sourceFetcher = { listOf(article, article) },
                onTasksSubmitted = { registered = it.size },
                onTasksFinished = { removed = it.size }
            )

            assertEquals(2, registered)
            assertEquals(2, removed)
            assertEquals(2, round.succeededSources)
            assertEquals(0, round.failedSources)
            assertEquals(2, round.totalSources)
            assertEquals(listOf(article), round.articles)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun eachCompletedSourceIsReportedBeforeTheWholeRoundReturns() {
        val executor = Executors.newFixedThreadPool(2)
        val first = NewsSource.Rss(NewsRssFeed("https://example.com/first.xml", "First", "example.com"))
        val second = NewsSource.Rss(NewsRssFeed("https://example.com/second.xml", "Second", "example.com"))
        val article = NewsFeedArticle(
            title = "Incremental headline",
            link = "https://example.com/article/incremental",
            publishedAt = "2026-12-16T08:00:00Z",
            summary = "Summary",
            publisher = "Example"
        )
        val completed = mutableListOf<List<NewsFeedArticle>>()
        try {
            val round = NewsRefreshPipeline.collectFeeds(
                executor = executor,
                sources = listOf(first, second),
                sourceFetcher = { source -> if (source == first) listOf(article) else emptyList() },
                onSourceCompleted = { completed += it }
            )
            assertEquals(2, completed.size)
            assertEquals(1, completed.sumOf { it.size })
            assertEquals(1, round.articles.size)
            assertEquals(2, round.succeededSources)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test(expected = java.io.IOException::class)
    fun sourcePersistenceCallbackFailureAbortsTheRoundInsteadOfBeingCountedAsFeedFailure() {
        val executor = Executors.newFixedThreadPool(1)
        val source = NewsSource.Rss(NewsRssFeed("https://example.com/callback.xml", "Callback", "example.com"))
        try {
            NewsRefreshPipeline.collectFeeds(
                executor = executor,
                sources = listOf(source),
                sourceFetcher = { emptyList() },
                onSourceCompleted = { throw java.io.IOException("database write failed") }
            )
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun generatedSectionArticlesAreExplicitlySummaryOnly() {
        val article = generatedSectionFeedArticle(
            title = "Generated source headline",
            link = "https://example.com/generated/1",
            publishedAt = "2026-12-15T10:00:00Z",
            summary = "Only the listing summary is available",
            publisher = "Generated source"
        )

        assertEquals("Only the listing summary is available", article.content)
        assertEquals(ArticleContentCoverage.SUMMARY_ONLY, article.contentCoverage)
    }

    @Test
    fun failedLifecycleRegistrationCancelsEverySubmittedFeedTask() {
        val executor = Executors.newFixedThreadPool(2)
        val source = NewsSource.Rss(NewsRssFeed("https://example.com/rss", "Example", "example.com"))
        val releaseFetcher = CountDownLatch(1)
        var submitted: List<Future<List<NewsFeedArticle>>> = emptyList()
        var finished = false
        try {
            val error = runCatching {
                NewsRefreshPipeline.collectFeeds(
                    executor = executor,
                    sources = listOf(source, source),
                    sourceFetcher = {
                        releaseFetcher.await(5, TimeUnit.SECONDS)
                        emptyList()
                    },
                    onTasksSubmitted = {
                        submitted = it.toList()
                        throw InterruptedException("simulated foreground stop before registration")
                    },
                    onTasksFinished = { finished = true }
                )
            }.exceptionOrNull()

            assertTrue(error is InterruptedException)
            assertEquals(2, submitted.size)
            assertTrue(submitted.all { it.isCancelled })
            assertTrue(finished)
        } finally {
            releaseFetcher.countDown()
            executor.shutdownNow()
        }
    }
}
