package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NewsRefreshPipelineTest {
    @Test
    fun sharedArchivePipelineInsertsNewArticlesOnceAndKeepsExistingArchive() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("atlas_news_archive.db")
        val db = NewsArchiveDbHelper(context)
        val article = NewsFeedArticle(
            title = "Parliament passes emergency sanctions law",
            link = "https://example.com/news/unique-shared-pipeline-test",
            publishedAt = "2026-12-15T10:00:00Z",
            summary = "The parliament approved a new sanctions law.",
            content = "The parliament approved a new sanctions law after a public vote.",
            publisher = "Example News",
            contentCoverage = ArticleContentCoverage.RSS_SYNDICATED
        )

        val inserted = NewsRefreshPipeline.saveNewArticles(db, listOf(article))
        val duplicateInsert = NewsRefreshPipeline.saveNewArticles(db, listOf(article))

        assertEquals(1, inserted)
        assertEquals(0, duplicateInsert)
        assertEquals(1, db.getTotalArticleCount())
        assertTrue(db.getKnownArticleLinks(listOf(article.link)).contains(article.link))
    }

    @Test
    fun sameFeedIdentityWithChangedArticleUrlDoesNotCountAsNew() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("atlas_news_archive.db")
        val db = NewsArchiveDbHelper(context)
        val first = NewsFeedArticle(
            title = "Same report",
            link = "https://example.com/news/old-url",
            publishedAt = "2026-12-16T08:00:00Z",
            summary = "Summary",
            publisher = "Example",
            identity = "https://example.com/rss|tag:example.com,2026:item-42"
        )
        val updatedUrl = first.copy(link = "https://example.com/news/new-url")

        assertEquals(1, NewsRefreshPipeline.saveNewArticles(db, listOf(first)))
        assertEquals(1, db.getPendingNewArticleCount())
        assertEquals(0, NewsRefreshPipeline.saveNewArticles(db, listOf(updatedUrl)))
        assertEquals(1, db.getPendingNewArticleCount())
        assertEquals(1, db.getTotalArticleCount())

        // Simulate process/activity interruption before the source round reaches its decision.
        val reopenedDb = NewsArchiveDbHelper(context)
        assertEquals(1, reopenedDb.getPendingNewArticleCount())
        reopenedDb.clearPendingNewArticleCount()
        assertEquals(0, db.getPendingNewArticleCount())
    }
}
