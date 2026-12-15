package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.ByteArrayInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewsArchiveRatingIntegrationTest {
    private lateinit var context: Context
    private lateinit var database: NewsArchiveDbHelper

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("atlas_news_archive.db")
        database = NewsArchiveDbHelper(context)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase("atlas_news_archive.db")
    }

    @Test
    fun versionTenArchiveMigratesWithoutLosingBodyOrCategories() {
        database.close()
        context.deleteDatabase("atlas_news_archive.db")
        val body = "旧版归档正文必须在升级后完整保留。"
        val legacy = object : SQLiteOpenHelper(context, "atlas_news_archive.db", null, 10) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE articles (
                        link TEXT PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        published_at TEXT NOT NULL DEFAULT '',
                        published_at_epoch INTEGER NOT NULL DEFAULT 0,
                        summary TEXT NOT NULL DEFAULT '',
                        saved_at INTEGER NOT NULL,
                        classification_version INTEGER NOT NULL DEFAULT 0,
                        content_compressed BLOB,
                        publisher TEXT NOT NULL DEFAULT ''
                    )
                """.trimIndent())
                db.execSQL("CREATE TABLE categories (name TEXT PRIMARY KEY NOT NULL, created_at INTEGER NOT NULL)")
                db.execSQL("""
                    CREATE TABLE article_categories (
                        article_link TEXT NOT NULL,
                        category TEXT NOT NULL,
                        PRIMARY KEY (article_link, category),
                        FOREIGN KEY (article_link) REFERENCES articles(link) ON DELETE CASCADE
                    )
                """.trimIndent())
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val link = "https://example.com/legacy-article"
        legacy.writableDatabase.apply {
            insert("articles", null, ContentValues().apply {
                put("link", link)
                put("title", "旧版归档文章")
                put("published_at", "2026-12-14T08:00:00Z")
                put("published_at_epoch", 1_765_700_000_000L)
                put("summary", "旧版摘要")
                put("saved_at", 1L)
                put("classification_version", 10)
                put("content_compressed", ArticleContentCompression.compress(body))
                put("publisher", "")
            })
            insert("categories", null, ContentValues().apply {
                put("name", "历史")
                put("created_at", 1L)
            })
            insert("article_categories", null, ContentValues().apply {
                put("article_link", link)
                put("category", "历史")
            })
        }
        legacy.close()

        database = NewsArchiveDbHelper(context)
        val restored = database.getArticlesByCategory("历史", limit = 10, offset = 0).single()
        assertEquals(body, restored.content)
        assertEquals(ArticleContentCoverage.UNKNOWN, restored.contentCoverage)
    }

    @Test
    fun parsedRssArticleSurvivesCompressionCategoryReadAndLocalImpactRating() {
        val link = "https://example.com/articles/cross-border-energy-outage"
        val body = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。"
        val xml = """<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
            <channel><item>
            <title>多个国家能源供应中断已发生</title>
            <link>$link</link>
            <description><![CDATA[多个国家能源供应出现持续中断。]]></description>
            <content:encoded><![CDATA[$body]]></content:encoded>
            </item></channel></rss>"""
        val feed = NewsRssFeed("https://feeds.example.com/news.xml", "示例新闻源", "example.com")
        val parsed = NewsRssArticleParser.parse(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), feed
        ).single()

        database.saveArticles(listOf(ArchivedArticle(
            title = parsed.title,
            link = parsed.link,
            publishedAt = "2026-12-15T08:00:00Z",
            summary = parsed.summary,
            categories = listOf("经济与金融", "国际关系"),
            classificationVersion = 11,
            content = parsed.content,
            publisher = parsed.publisher,
            contentCoverage = parsed.contentCoverage
        )))

        val restored = database.getArticlesByCategory("经济与金融", limit = 10, offset = 0).single()
        assertEquals(body, restored.content)
        assertEquals(ArticleContentCoverage.RSS_SYNDICATED, restored.contentCoverage)
        assertEquals(body, database.getArticleContent(link))
        assertEquals(2, database.getCategoryCounts().size)

        val rating = ImpactRatingEngine.rate(ImpactArticle(
            title = restored.title, summary = restored.summary, content = restored.content
        ))
        assertEquals(ImpactRatingStatus.RATED, rating.ratingStatus)
        assertEquals(4, rating.level)
    }
    @Test
    fun webpageBodyFetchQueueHonorsCooldownAndStoresVerifiedCoverage() {
        val link = "https://example.com/article/body-fetch"
        database.saveArticles(listOf(ArchivedArticle(
            title = "需要补充正文的报道",
            link = link,
            publishedAt = "2026-12-15T08:00:00Z",
            summary = "RSS 摘要。",
            categories = listOf("国际关系"),
            classificationVersion = 11,
            contentCoverage = ArticleContentCoverage.SUMMARY_ONLY
        )))

        val retryBefore = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        assertEquals(link, database.getArticlesNeedingContentFetch(10, retryBefore, System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L).single().link)

        val attemptedAt = System.currentTimeMillis()
        database.markContentFetchAttempted(link, attemptedAt)
        database.recordArticleLinkCheck(link, ArticlePageFetchStatus.AVAILABLE, attemptedAt)
        assertEquals(0, database.getArticlesNeedingContentFetch(10, attemptedAt - 24 * 60 * 60 * 1000L, attemptedAt - 7 * 24 * 60 * 60 * 1000L).size)

        val body = "网页正文包含事件背景、发展过程、影响范围和可核实事实。".repeat(8)
        database.updateArticleContent(link, body)
        database.recordArticleLinkCheck(link, ArticlePageFetchStatus.AVAILABLE)
        val restored = database.getArticlesByCategory("国际关系", limit = 10, offset = 0).single()
        assertEquals(body, restored.content)
        assertEquals(ArticleContentCoverage.WEBPAGE_FULL_TEXT, restored.contentCoverage)
        assertEquals(body, database.getArticlesForReclassification(10, 11).single().content)
        assertEquals(0, database.getArticlesNeedingContentFetch(10, System.currentTimeMillis(), System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L).size)
    }

    @Test
    fun confirmedMissingArticleIsHiddenButRetainedAndCanBeRestored() {
        val link = "https://example.com/article/temporarily-missing"
        val article = ArchivedArticle(
            title = "原文暂时不可用的报道",
            link = link,
            publishedAt = "2026-12-15T08:00:00Z",
            summary = "RSS 摘要。",
            categories = listOf("国际关系"),
            classificationVersion = 11,
            contentCoverage = ArticleContentCoverage.SUMMARY_ONLY
        )
        database.saveArticles(listOf(article))

        val now = System.currentTimeMillis()
        database.recordArticleLinkCheck(link, ArticlePageFetchStatus.GONE, now)
        assertTrue(database.getArticlesByCategory("国际关系", 10, 0).isEmpty())
        assertEquals(0, database.getCategoryCounts()["国际关系"] ?: 0)
        assertEquals(1, database.getTotalArticleCount())

        // Reclassification/save must preserve the hidden status and original record.
        database.saveArticles(listOf(article.copy(classificationVersion = 12)))
        assertTrue(database.getArticlesByCategory("国际关系", 10, 0).isEmpty())
        assertEquals(1, database.getTotalArticleCount())

        val oldCheck = now - 8 * 24 * 60 * 60 * 1000L
        database.recordArticleLinkCheck(link, ArticlePageFetchStatus.GONE, oldCheck)
        val dueForRecheck = database.getArticlesNeedingContentFetch(
            10,
            now - 24 * 60 * 60 * 1000L,
            now - 7 * 24 * 60 * 60 * 1000L
        )
        assertEquals(link, dueForRecheck.single().link)

        database.recordArticleLinkCheck(link, ArticlePageFetchStatus.AVAILABLE, now)
        assertEquals(1, database.getArticlesByCategory("国际关系", 10, 0).size)
        assertEquals(1, database.getCategoryCounts()["国际关系"])
        assertEquals(1, database.getTotalArticleCount())
    }

    @Test
    fun versionOneArchiveMigratesThroughEverySchemaStepToVersionThirteen() {
        database.close()
        context.deleteDatabase("atlas_news_archive.db")
        val legacy = object : SQLiteOpenHelper(context, "atlas_news_archive.db", null, 1) {
            override fun onConfigure(db: SQLiteDatabase) {
                super.onConfigure(db)
                db.setForeignKeyConstraintsEnabled(true)
            }

            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE articles (
                        link TEXT PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        published_at TEXT NOT NULL DEFAULT '',
                        summary TEXT NOT NULL DEFAULT '',
                        saved_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE article_categories (
                        article_link TEXT NOT NULL,
                        category TEXT NOT NULL,
                        PRIMARY KEY (article_link, category),
                        FOREIGN KEY (article_link) REFERENCES articles(link) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX idx_article_categories_category ON article_categories(category)")
                db.execSQL("CREATE INDEX idx_articles_published_at ON articles(published_at)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val link = "https://example.com/version-one-archive"
        legacy.writableDatabase.apply {
            insert("articles", null, ContentValues().apply {
                put("link", link)
                put("title", "v1 历史归档")
                put("published_at", "2024-06-01T10:00:00Z")
                put("summary", "必须保留的最早版本摘要")
                put("saved_at", 1L)
            })
            insert("article_categories", null, ContentValues().apply {
                put("article_link", link)
                put("category", "旧类别")
            })
        }
        legacy.close()

        database = NewsArchiveDbHelper(context)
        val restored = database.getArticlesForReclassification(10, 11).single()
        assertEquals(link, restored.link)
        assertEquals("v1 历史归档", restored.title)
        assertEquals("必须保留的最早版本摘要", restored.summary)
        assertEquals("2024-06-01T10:00:00Z", restored.publishedAt)
        assertEquals(1, database.getTotalArticleCount())

        // v1 category assignments are intentionally rebuilt by the current classifier.
        assertTrue(database.getCategoryCounts().isEmpty())
        assertTrue(database.getArticlesByCategory("旧类别", 10, 0).isEmpty())

        val columns = mutableSetOf<String>()
        database.readableDatabase.rawQuery("PRAGMA table_info(articles)", null).use { cursor ->
            while (cursor.moveToNext()) columns += cursor.getString(1)
        }
        assertTrue("content_compressed" in columns)
        assertTrue("content_coverage" in columns)
        assertTrue("content_fetch_attempted_at" in columns)
        assertTrue("link_status" in columns)
        assertTrue("link_checked_at" in columns)
        assertTrue("category_locked" !in columns)

        database.readableDatabase.rawQuery(
            "SELECT content_coverage, content_fetch_attempted_at, link_status, link_checked_at FROM articles WHERE link = ?",
            arrayOf(link)
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("unknown", cursor.getString(0))
            assertEquals(0L, cursor.getLong(1))
            assertEquals("unknown", cursor.getString(2))
            assertEquals(0L, cursor.getLong(3))
        }
    }

    @Test
    fun archiveInsertCountDrivesTheSameStopOrContinuePolicyAsRefresh() {
        val first = ArchivedArticle(
            title = "第一篇新报道",
            link = "https://example.com/new-one",
            publishedAt = "2026-12-15T08:00:00Z",
            summary = "摘要",
            categories = listOf("国际关系"),
            classificationVersion = 11
        )
        val second = first.copy(
            title = "第二篇新报道",
            link = "https://example.com/new-two"
        )

        val firstRoundInserted = database.saveArticles(listOf(first, second))
        assertEquals(2, firstRoundInserted)
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(firstRoundInserted, 4, 0, 4)
        )

        // Replaying the same RSS entries must not count as new articles.
        val duplicateRoundInserted = database.saveArticles(listOf(first, second))
        assertEquals(0, duplicateRoundInserted)
        assertEquals(
            NewsRefreshDecision.CONTINUE_ON_NEXT_INTERVAL,
            NewsRefreshDecision.decide(duplicateRoundInserted, 4, 0, 4)
        )

        // A truly new link is counted once even when the round also includes an old link.
        val mixedRoundInserted = database.saveArticles(listOf(first, first.copy(link = "https://example.com/new-three")))
        assertEquals(1, mixedRoundInserted)
        assertEquals(
            NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES,
            NewsRefreshDecision.decide(mixedRoundInserted, 4, 0, 4)
        )
    }

}
