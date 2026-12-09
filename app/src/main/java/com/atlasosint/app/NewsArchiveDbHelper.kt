package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ArchivedArticle(
    val title: String,
    val link: String,
    val publishedAt: String,
    val summary: String,
    val categories: List<String>
)

class NewsArchiveDbHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Category assignments are rebuilt from article headline and summary by the app.
        if (oldVersion < 3) {
            db.delete("article_categories", null, null)
        }
    }

    fun saveArticles(articles: List<ArchivedArticle>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            articles.forEach { article ->
                val values = ContentValues().apply {
                    put("link", article.link)
                    put("title", article.title)
                    put("published_at", article.publishedAt)
                    put("summary", article.summary.take(MAX_SUMMARY_LENGTH))
                    put("saved_at", System.currentTimeMillis())
                }
                db.insertWithOnConflict("articles", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                db.delete("article_categories", "article_link = ?", arrayOf(article.link))
                article.categories.distinct().forEach { category ->
                    val categoryValues = ContentValues().apply {
                        put("article_link", article.link)
                        put("category", category)
                    }
                    db.insertWithOnConflict(
                        "article_categories", null, categoryValues, SQLiteDatabase.CONFLICT_IGNORE
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getCategoryCounts(): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        readableDatabase.rawQuery(
            """
            SELECT category, COUNT(*) AS article_count
            FROM article_categories
            GROUP BY category
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = cursor.getInt(1)
            }
        }
        return result
    }

    fun getArticlesByCategory(category: String, limit: Int, offset: Int): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT a.title, a.link, a.published_at, a.summary
            FROM articles a
            INNER JOIN article_categories c ON c.article_link = a.link
            WHERE c.category = ?
            ORDER BY
                CASE WHEN a.published_at = '' THEN a.saved_at ELSE 0 END DESC,
                a.published_at DESC
            LIMIT ? OFFSET ?
            """.trimIndent(),
            arrayOf(category, limit.toString(), offset.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ArchivedArticle(
                        title = cursor.getString(0),
                        link = cursor.getString(1),
                        publishedAt = cursor.getString(2),
                        summary = cursor.getString(3),
                        categories = listOf(category)
                    )
                )
            }
        }
        return result
    }

    fun getArticlesForReclassification(limit: Int, offset: Int): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT title, link, published_at, summary
            FROM articles
            ORDER BY saved_at DESC
            LIMIT ? OFFSET ?
            """.trimIndent(),
            arrayOf(limit.toString(), offset.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ArchivedArticle(
                        title = cursor.getString(0),
                        link = cursor.getString(1),
                        publishedAt = cursor.getString(2),
                        summary = cursor.getString(3),
                        categories = emptyList()
                    )
                )
            }
        }
        return result
    }

    fun getTotalArticleCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM articles", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    companion object {
        private const val DATABASE_NAME = "atlas_news_archive.db"
        private const val DATABASE_VERSION = 3
        private const val MAX_SUMMARY_LENGTH = 400
    }
}
