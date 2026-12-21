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
    val categories: List<String>,
    val classificationVersion: Int = 0,
    val content: String = "",
    val publisher: String = "",
    val rating: QwenNewsRater.Result? = null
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
                published_at_epoch INTEGER NOT NULL DEFAULT 0,
                summary TEXT NOT NULL DEFAULT '',
                saved_at INTEGER NOT NULL,
                classification_version INTEGER NOT NULL DEFAULT 0,
                content_compressed BLOB,
                publisher TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE categories (
                name TEXT PRIMARY KEY NOT NULL,
                created_at INTEGER NOT NULL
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
        db.execSQL(
            """
            CREATE TABLE article_ratings (
                link TEXT PRIMARY KEY NOT NULL,
                level INTEGER NOT NULL,
                label TEXT NOT NULL,
                summary TEXT NOT NULL DEFAULT '',
                rationale TEXT NOT NULL DEFAULT '',
                facts TEXT NOT NULL DEFAULT '',
                inferences TEXT NOT NULL DEFAULT '',
                uncertainties TEXT NOT NULL DEFAULT '',
                confidence REAL NOT NULL DEFAULT 0,
                used_fallback INTEGER NOT NULL DEFAULT 1,
                ai_pending INTEGER NOT NULL DEFAULT 0,
                rated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Category assignments are rebuilt from article headline and summary by the app.
        if (oldVersion < 3) {
            db.delete("article_categories", null, null)
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE articles ADD COLUMN category_locked INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "CREATE TABLE categories (name TEXT PRIMARY KEY NOT NULL, created_at INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO categories(name, created_at) SELECT DISTINCT category, ? FROM article_categories",
                arrayOf(System.currentTimeMillis())
            )
        }
        if (oldVersion < 6) {
            db.execSQL(
                "ALTER TABLE articles ADD COLUMN classification_version INTEGER NOT NULL DEFAULT 0"
            )
        }
        if (oldVersion < 7) {
            // Remove the obsolete manual-classification flag without losing archived
            // articles or their many-to-many category assignments.
            db.execSQL(
                "CREATE TEMP TABLE article_categories_backup AS " +
                    "SELECT article_link, category FROM article_categories"
            )
            db.execSQL(
                """
                CREATE TABLE articles_new (
                    link TEXT PRIMARY KEY NOT NULL,
                    title TEXT NOT NULL,
                    published_at TEXT NOT NULL DEFAULT '',
                    summary TEXT NOT NULL DEFAULT '',
                    saved_at INTEGER NOT NULL,
                    classification_version INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO articles_new(link, title, published_at, summary, saved_at, classification_version)
                SELECT link, title, published_at, summary, saved_at, classification_version
                FROM articles
                """.trimIndent()
            )
            db.execSQL("DROP TABLE articles")
            db.execSQL("DROP TABLE article_categories")
            db.execSQL("ALTER TABLE articles_new RENAME TO articles")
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
            db.execSQL(
                """
                INSERT OR IGNORE INTO article_categories(article_link, category)
                SELECT b.article_link, b.category
                FROM article_categories_backup b
                INNER JOIN articles a ON a.link = b.article_link
                """.trimIndent()
            )
            db.execSQL("DROP TABLE article_categories_backup")
            db.execSQL("CREATE INDEX idx_article_categories_category ON article_categories(category)")
            db.execSQL("CREATE INDEX idx_articles_published_at ON articles(published_at)")
        }
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE articles ADD COLUMN content_compressed BLOB")
        }
        if (oldVersion < 9) {
            db.execSQL("ALTER TABLE articles ADD COLUMN publisher TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 11) {
            db.execSQL(
                """
                CREATE TABLE article_ratings (
                    link TEXT PRIMARY KEY NOT NULL,
                    level INTEGER NOT NULL,
                    label TEXT NOT NULL,
                    summary TEXT NOT NULL DEFAULT '',
                    rationale TEXT NOT NULL DEFAULT '',
                    facts TEXT NOT NULL DEFAULT '',
                    inferences TEXT NOT NULL DEFAULT '',
                    uncertainties TEXT NOT NULL DEFAULT '',
                    confidence REAL NOT NULL DEFAULT 0,
                    used_fallback INTEGER NOT NULL DEFAULT 1,
                    ai_pending INTEGER NOT NULL DEFAULT 0,
                    rated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 10) {
            db.execSQL("ALTER TABLE articles ADD COLUMN published_at_epoch INTEGER NOT NULL DEFAULT 0")
            val oldDates = mutableListOf<Pair<String, String>>()
            db.rawQuery("SELECT link, published_at FROM articles", null).use { cursor ->
                while (cursor.moveToNext()) oldDates += cursor.getString(0) to cursor.getString(1).orEmpty()
            }
            oldDates.forEach { (link, rawDate) ->
                val epoch = NewsPublicationTime.parseEpochMillis(rawDate) ?: 0L
                val values = ContentValues().apply { put("published_at_epoch", epoch) }
                db.update("articles", values, "link = ?", arrayOf(link))
            }
            // Publisher labels are intentionally removed from the article list UI and archive.
            db.execSQL("UPDATE articles SET publisher = ''")
        }
    }

    fun saveArticles(articles: List<ArchivedArticle>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            articles.forEach { article ->
                val categories = article.categories
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                val existingBody = if (article.content.isBlank()) {
                    db.rawQuery("SELECT content_compressed FROM articles WHERE link = ?", arrayOf(article.link)).use { cursor ->
                        if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getBlob(0) else null
                    }
                } else null
                val values = ContentValues().apply {
                    put("link", article.link)
                    put("title", article.title)
                    put("published_at", article.publishedAt)
                    put("published_at_epoch", NewsPublicationTime.parseEpochMillis(article.publishedAt) ?: 0L)
                    put("summary", article.summary.take(MAX_SUMMARY_LENGTH))
                    if (article.content.isNotBlank()) put("content_compressed", ArticleContentCompression.compress(article.content))
                    else if (existingBody != null) put("content_compressed", existingBody)
                    put("saved_at", System.currentTimeMillis())
                    put("classification_version", article.classificationVersion)
                    put("publisher", "")
                }
                db.insertWithOnConflict(
                    "articles", null, values, SQLiteDatabase.CONFLICT_REPLACE
                )

                // Replace the article's previous assignments with every automatic category.
                db.delete("article_categories", "article_link = ?", arrayOf(article.link))
                categories.forEach { category ->
                    val catalogValues = ContentValues().apply {
                        put("name", category)
                        put("created_at", System.currentTimeMillis())
                    }
                    db.insertWithOnConflict(
                        "categories", null, catalogValues, SQLiteDatabase.CONFLICT_IGNORE
                    )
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

    fun getKnownArticleLinks(links: List<String>): Set<String> {
        val uniqueLinks = links.distinct()
        if (uniqueLinks.isEmpty()) return emptySet()

        // Android devices may use SQLite builds with the older 999-variable limit.
        // Keep each IN query below that limit and merge results across batches.
        val result = linkedSetOf<String>()
        chunkArticleLinks(uniqueLinks).forEach { batch ->
            val placeholders = batch.joinToString(",") { "?" }
            readableDatabase.rawQuery(
                "SELECT link FROM articles WHERE link IN ($placeholders)",
                batch.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) result.add(cursor.getString(0))
            }
        }
        return result
    }

    fun deleteArticlesByLinks(links: List<String>) {
        val uniqueLinks = links.distinct()
        if (uniqueLinks.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            uniqueLinks.chunked(MAX_SQLITE_BIND_PARAMETERS).forEach { batch ->
                val placeholders = batch.joinToString(",") { "?" }
                db.delete("articles", "link IN ($placeholders)", batch.toTypedArray())
            }
            uniqueLinks.chunked(MAX_SQLITE_BIND_PARAMETERS).forEach { batch ->
                val placeholders = batch.joinToString(",") { "?" }
                db.delete("article_ratings", "link IN ($placeholders)", batch.toTypedArray())
            }
            db.execSQL(
                "DELETE FROM categories WHERE NOT EXISTS (" +
                    "SELECT 1 FROM article_categories WHERE article_categories.category = categories.name)"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun saveRating(link: String, result: QwenNewsRater.Result, aiPending: Boolean = false) {
        val values = ContentValues().apply {
            put("link", link)
            put("level", result.level)
            put("label", result.label)
            put("summary", result.summary)
            put("rationale", result.rationale)
            put("facts", result.facts)
            put("inferences", result.inferences)
            put("uncertainties", result.uncertainties)
            put("confidence", result.confidence)
            put("used_fallback", if (result.usedFallback) 1 else 0)
            put("ai_pending", if (aiPending) 1 else 0)
            put("rated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            "article_ratings", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun markRecentFallbackRatingsPending(limit: Int) {
        if (limit <= 0) return
        // Historical rule-based grades are not AI results. Re-queue them for genuine
        // model inference and clear the displayed grade until inference succeeds.
        writableDatabase.execSQL(
            """
            UPDATE article_ratings
            SET level = 0,
                label = 'AI 评级中',
                summary = '',
                rationale = '等待 Qwen 模型完成事件影响评估。',
                facts = '',
                inferences = '',
                uncertainties = '',
                confidence = 0,
                used_fallback = 0,
                ai_pending = 1,
                rated_at = ?
            WHERE used_fallback = 1 OR level = 0
            """.trimIndent(),
            arrayOf(System.currentTimeMillis())
        )
    }

    fun getArticlesWithoutRating(limit: Int): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT a.title, a.link, a.published_at, a.summary, a.publisher, a.content_compressed
            FROM articles a
            LEFT JOIN article_ratings r ON r.link = a.link
            WHERE r.link IS NULL
            ORDER BY a.published_at_epoch DESC, a.saved_at DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += ArchivedArticle(
                    title = cursor.getString(0),
                    link = cursor.getString(1),
                    publishedAt = cursor.getString(2),
                    summary = cursor.getString(3),
                    categories = emptyList(),
                    publisher = cursor.getString(4).orEmpty(),
                    content = if (cursor.isNull(5)) "" else ArticleContentCompression.decompress(cursor.getBlob(5))
                )
            }
        }
        return result
    }

    fun getPendingQwenRatings(limit: Int): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT a.title, a.link, a.published_at, a.summary, a.publisher, a.content_compressed
            FROM articles a
            INNER JOIN article_ratings r ON r.link = a.link
            WHERE r.ai_pending = 1
            ORDER BY a.published_at_epoch DESC, a.saved_at DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += ArchivedArticle(
                    title = cursor.getString(0),
                    link = cursor.getString(1),
                    publishedAt = cursor.getString(2),
                    summary = cursor.getString(3),
                    categories = emptyList(),
                    publisher = cursor.getString(4).orEmpty(),
                    content = if (cursor.isNull(5)) "" else ArticleContentCompression.decompress(cursor.getBlob(5))
                )
            }
        }
        return result
    }

    fun getCategoryCounts(): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        readableDatabase.rawQuery(
            """
            SELECT c.name, COUNT(ac.article_link) AS article_count
            FROM categories c
            INNER JOIN article_categories ac ON ac.category = c.name
            GROUP BY c.name
            ORDER BY c.name COLLATE NOCASE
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
            SELECT a.title, a.link, a.published_at, a.summary, a.publisher, a.content_compressed,
                   r.level, r.label, r.summary, r.rationale, r.facts, r.inferences,
                   r.uncertainties, r.confidence, r.used_fallback
            FROM articles a
            INNER JOIN article_categories c ON c.article_link = a.link
            LEFT JOIN article_ratings r ON r.link = a.link
            WHERE c.category = ?
            ORDER BY
                a.published_at_epoch DESC,
                a.saved_at DESC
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
                        categories = listOf(category),
                        publisher = cursor.getString(4).orEmpty(),
                        content = if (cursor.isNull(5)) "" else
                            ArticleContentCompression.decompress(cursor.getBlob(5)),
                        rating = if (cursor.isNull(6)) null else QwenNewsRater.Result(
                            level = cursor.getInt(6),
                            label = cursor.getString(7),
                            summary = cursor.getString(8).orEmpty(),
                            rationale = cursor.getString(9).orEmpty(),
                            facts = cursor.getString(10).orEmpty(),
                            inferences = cursor.getString(11).orEmpty(),
                            uncertainties = cursor.getString(12).orEmpty(),
                            confidence = cursor.getDouble(13),
                            usedFallback = cursor.getInt(14) != 0
                        )
                    )
                )
            }
        }
        return result
    }

    fun getArticlesForReclassification(limit: Int, requiredVersion: Int): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT title, link, published_at, summary, classification_version, content_compressed, publisher
            FROM articles
            WHERE classification_version < ?
            ORDER BY link ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(requiredVersion.toString(), limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ArchivedArticle(
                        title = cursor.getString(0),
                        link = cursor.getString(1),
                        publishedAt = cursor.getString(2),
                        summary = cursor.getString(3),
                        categories = emptyList(),
                        classificationVersion = cursor.getInt(4),
                        content = if (cursor.isNull(5)) "" else
                            ArticleContentCompression.decompress(cursor.getBlob(5)),
                        publisher = cursor.getString(6).orEmpty()
                    )
                )
            }
        }
        return result
    }

    fun getArticleContent(link: String): String? {
        readableDatabase.rawQuery("SELECT content_compressed FROM articles WHERE link = ?", arrayOf(link)).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) return null
            return ArticleContentCompression.decompress(cursor.getBlob(0))
        }
    }

    fun getTotalArticleCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM articles", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    companion object {
        private const val DATABASE_NAME = "atlas_news_archive.db"
        private const val DATABASE_VERSION = 11
        private const val MAX_SQLITE_BIND_PARAMETERS = 400
        private const val MAX_SUMMARY_LENGTH = 400

        internal fun chunkArticleLinks(links: List<String>): List<List<String>> =
            links.chunked(MAX_SQLITE_BIND_PARAMETERS)
    }
}
