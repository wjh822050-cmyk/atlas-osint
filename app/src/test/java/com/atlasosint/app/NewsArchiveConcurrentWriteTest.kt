package com.atlasosint.app

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewsArchiveConcurrentWriteTest {
    private lateinit var context: Context
    private lateinit var firstDb: NewsArchiveDbHelper
    private lateinit var secondDb: NewsArchiveDbHelper

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("atlas_news_archive.db")
        firstDb = NewsArchiveDbHelper.getInstance(context)
        secondDb = NewsArchiveDbHelper.getInstance(context)
        assertSame(firstDb, secondDb)
    }

    @After
    fun tearDown() {
        firstDb.close()
        context.deleteDatabase("atlas_news_archive.db")
    }

    @Test
    fun concurrentForegroundAndWorkerStyleTransactionsKeepEveryArticleAndCategory() {
        val start = CountDownLatch(1)
        val writers = Executors.newFixedThreadPool(2)
        try {
            val first = writers.submit(Callable {
                start.await()
                firstDb.saveArticles(articles("foreground", 40))
            })
            val second = writers.submit(Callable {
                start.await()
                secondDb.saveArticles(articles("worker", 40))
            })

            start.countDown()
            assertEquals(40, first.get(30, TimeUnit.SECONDS))
            assertEquals(40, second.get(30, TimeUnit.SECONDS))
            assertEquals(80, firstDb.getCategoryCounts()["并发写入验证"] ?: 0)
        } finally {
            writers.shutdownNow()
        }
    }

    private fun articles(prefix: String, count: Int) = (0 until count).map { index ->
        ArchivedArticle(
            title = "$prefix article $index",
            link = "https://example.com/$prefix/$index",
            publishedAt = "2026-12-15T08:00:00Z",
            summary = "Concurrent archive write test",
            categories = listOf("并发写入验证"),
            classificationVersion = 11
        )
    }
}
