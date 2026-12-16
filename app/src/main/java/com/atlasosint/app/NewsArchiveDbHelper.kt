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
    val contentCoverage: ArticleContentCoverage = ArticleContentCoverage.UNKNOWN,
    val linkStatus: ArticleLinkStatus = ArticleLinkStatus.UNKNOWN,
    val contentFetchAttemptedAt: Long = 0L,
    val identity: String = ""
)

class NewsArchiveDbHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    private data class ExistingArticleMetadata(
        val contentCompressed: ByteArray?,
        val contentCoverage: String,
        val contentFetchAttemptedAt: Long,
        val linkStatus: ArticleLinkStatus,
        val linkCheckedAt: Long,
        val identity: String
    )

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS articles (
                link TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                published_at TEXT NOT NULL DEFAULT '',
                published_at_epoch INTEGER NOT NULL DEFAULT 0,
                summary TEXT NOT NULL DEFAULT '',
                saved_at INTEGER NOT NULL,
                classification_version INTEGER NOT NULL DEFAULT 0,
                content_compressed BLOB,
                publisher TEXT NOT NULL DEFAULT '',
                content_coverage TEXT NOT NULL DEFAULT 'unknown',
                content_fetch_attempted_at INTEGER NOT NULL DEFAULT 0,
                link_status TEXT NOT NULL DEFAULT 'unknown',
                link_checked_at INTEGER NOT NULL DEFAULT 0,
                article_identity TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_articles_identity ON articles(article_identity) WHERE article_identity != ''")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS refresh_state (id INTEGER PRIMARY KEY CHECK(id = 1), pending_new_count INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("INSERT OR IGNORE INTO refresh_state(id, pending_new_count) VALUES(1, 0)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS categories (
                name TEXT PRIMARY KEY NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS article_categories (
                article_link TEXT NOT NULL,
                category TEXT NOT NULL,
                PRIMARY KEY (article_link, category),
                FOREIGN KEY (article_link) REFERENCES articles(link) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_article_categories_category ON article_categories(category)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_articles_published_at ON articles(published_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_articles_link_status_checked_at ON articles(link_status, link_checked_at)")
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
        if (oldVersion < 11) {
            // Legacy RSS text mixed summaries and body fields; completeness cannot be inferred.
            db.execSQL("ALTER TABLE articles ADD COLUMN content_coverage TEXT NOT NULL DEFAULT 'unknown'")
        }
        if (oldVersion < 12) {
            // Track bounded full-text fetch attempts so failed pages do not retry every refresh.
            db.execSQL("ALTER TABLE articles ADD COLUMN content_fetch_attempted_at INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 13) {
            // Keep unreachable articles in the archive and hide them only after confirmed 404/410.
            db.execSQL("ALTER TABLE articles ADD COLUMN link_status TEXT NOT NULL DEFAULT 'unknown'")
            db.execSQL("ALTER TABLE articles ADD COLUMN link_checked_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX idx_articles_link_status_checked_at ON articles(link_status, link_checked_at)")
        }
        if (oldVersion < 14) {
            // RSS GUID and Atom id remain stable when an article URL changes.
            db.execSQL("ALTER TABLE articles ADD COLUMN article_identity TEXT NOT NULL DEFAULT ''")
        }
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_articles_identity ON articles(article_identity) WHERE article_identity != ''")
        if (oldVersion < 15) {
            // Preserve new-item detection when a foreground round is interrupted mid-feed.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS refresh_state (id INTEGER PRIMARY KEY CHECK(id = 1), pending_new_count INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("INSERT OR IGNORE INTO refresh_state(id, pending_new_count) VALUES(1, 0)")
        }
    }

    fun saveArticles(articles: List<ArchivedArticle>): Int {
        val db = writableDatabase
        var insertedCount = 0
        db.beginTransaction()
        try {
            articles.forEach { article ->
                val categories = article.categories
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                val existingMetadata = db.rawQuery(
                    "SELECT content_compressed, content_coverage, content_fetch_attempted_at, link_status, link_checked_at, article_identity FROM articles WHERE link = ?",
                    arrayOf(article.link)
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        ExistingArticleMetadata(
                            contentCompressed = if (cursor.isNull(0)) null else cursor.getBlob(0),
                            contentCoverage = cursor.getString(1).orEmpty(),
                            contentFetchAttemptedAt = cursor.getLong(2),
                            linkStatus = ArticleLinkStatus.fromDb(cursor.getString(3)),
                            linkCheckedAt = cursor.getLong(4),
                            identity = cursor.getString(5).orEmpty()
                        )
                    } else null
                }
                val identityAlreadyArchived = article.identity.isNotBlank() &&
                    db.rawQuery(
                        "SELECT 1 FROM articles WHERE article_identity = ? AND link != ? LIMIT 1",
                        arrayOf(article.identity, article.link)
                    ).use { it.moveToFirst() }
                if (identityAlreadyArchived) return@forEach

                val values = ContentValues().apply {
                    put("link", article.link)
                    put("article_identity", article.identity.ifBlank { existingMetadata?.identity.orEmpty() })
                    put("title", article.title)
                    put("published_at", article.publishedAt)
                    put("published_at_epoch", NewsPublicationTime.parseEpochMillis(article.publishedAt) ?: 0L)
                    put("summary", article.summary.take(MAX_SUMMARY_LENGTH))
                    if (article.content.isNotBlank()) {
                        put("content_compressed", ArticleContentCompression.compress(article.content))
                        put("content_coverage", article.contentCoverage.dbValue)
                    } else if (existingMetadata?.contentCompressed != null) {
                        put("content_compressed", existingMetadata.contentCompressed)
                        put("content_coverage", existingMetadata.contentCoverage)
                    } else {
                        put("content_coverage", article.contentCoverage.dbValue)
                    }
                    put(
                        "content_fetch_attempted_at",
                        if (article.contentCoverage == ArticleContentCoverage.WEBPAGE_FULL_TEXT) {
                            System.currentTimeMillis()
                        } else {
                            existingMetadata?.contentFetchAttemptedAt ?: 0L
                        }
                    )
                    put("link_status", existingMetadata?.linkStatus?.dbValue ?: article.linkStatus.dbValue)
                    put("link_checked_at", existingMetadata?.linkCheckedAt ?: 0L)
                    put("saved_at", System.currentTimeMillis())
                    put("classification_version", article.classificationVersion)
                    put("publisher", "")
                }
                val insertedRowId = if (existingMetadata != null) {
                    db.update("articles", values, "link = ?", arrayOf(article.link)).toLong()
                } else {
                    db.insertWithOnConflict(
                        "articles", null, values, SQLiteDatabase.CONFLICT_IGNORE
                    )
                }
                if (existingMetadata == null && insertedRowId != -1L) {
                    insertedCount++
                } else if (existingMetadata == null) {
                    // CONFLICT_IGNORE can reject an insert on the stable-identity index.
                    // Do not write category rows for an article row that was not inserted.
                    return@forEach
                }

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
            if (insertedCount > 0) {
                db.execSQL(
                    "UPDATE refresh_state SET pending_new_count = pending_new_count + ? WHERE id = 1",
                    arrayOf(insertedCount)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return insertedCount
    }

    fun getPendingNewArticleCount(): Int {
        readableDatabase.rawQuery(
            "SELECT pending_new_count FROM refresh_state WHERE id = 1",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun clearPendingNewArticleCount() {
        writableDatabase.execSQL("UPDATE refresh_state SET pending_new_count = 0 WHERE id = 1")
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
            db.execSQL(
                "DELETE FROM categories WHERE NOT EXISTS (" +
                    "SELECT 1 FROM article_categories WHERE article_categories.category = categories.name)"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getCategoryCounts(): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        readableDatabase.rawQuery(
            """
            SELECT c.name, COUNT(ac.article_link) AS article_count
            FROM categories c
            INNER JOIN article_categories ac ON ac.category = c.name
            INNER JOIN articles a ON a.link = ac.article_link
            WHERE a.link_status != 'unavailable'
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
            SELECT a.title, a.link, a.published_at, a.summary, a.content_compressed, a.publisher, a.content_coverage
            FROM articles a
            INNER JOIN article_categories c ON c.article_link = a.link
            WHERE c.category = ?
              AND a.link_status != 'unavailable'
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
                        content = if (cursor.isNull(4)) "" else
                            ArticleContentCompression.decompress(cursor.getBlob(4)),
                        publisher = cursor.getString(5).orEmpty(),
                        contentCoverage = ArticleContentCoverage.fromDb(cursor.getString(6))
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
            SELECT title, link, published_at, summary, classification_version, content_compressed, publisher, content_coverage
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
                        publisher = cursor.getString(6).orEmpty(),
                        contentCoverage = ArticleContentCoverage.fromDb(cursor.getString(7))
                    )
                )
            }
        }
        return result
    }

    fun getArticlesNeedingContentFetch(
        limit: Int,
        retryBefore: Long,
        linkRecheckBefore: Long
    ): List<ArchivedArticle> {
        val result = mutableListOf<ArchivedArticle>()
        readableDatabase.rawQuery(
            """
            SELECT title, link, published_at, summary, content_compressed, content_coverage,
                   link_status, content_fetch_attempted_at
            FROM articles
            WHERE (
                (link_status != ? AND content_coverage != ? AND content_fetch_attempted_at < ?)
                OR link_checked_at < ?
            )
            ORDER BY link_checked_at ASC, content_fetch_attempted_at ASC, saved_at DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(
                ArticleLinkStatus.UNAVAILABLE.dbValue,
                ArticleContentCoverage.WEBPAGE_FULL_TEXT.dbValue,
                retryBefore.toString(),
                linkRecheckBefore.toString(),
                limit.toString()
            )
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += ArchivedArticle(
                    title = cursor.getString(0),
                    link = cursor.getString(1),
                    publishedAt = cursor.getString(2),
                    summary = cursor.getString(3),
                    categories = emptyList(),
                    content = if (cursor.isNull(4)) "" else
                        ArticleContentCompression.decompress(cursor.getBlob(4)),
                    contentCoverage = ArticleContentCoverage.fromDb(cursor.getString(5)),
                    linkStatus = ArticleLinkStatus.fromDb(cursor.getString(6)),
                    contentFetchAttemptedAt = cursor.getLong(7)
                )
            }
        }
        return result
    }

    fun markContentFetchAttempted(link: String, attemptedAt: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply { put("content_fetch_attempted_at", attemptedAt) }
        writableDatabase.update("articles", values, "link = ?", arrayOf(link))
    }

    fun recordArticleLinkCheck(
        link: String,
        status: ArticlePageFetchStatus,
        checkedAt: Long = System.currentTimeMillis()
    ) {
        val values = ContentValues().apply {
            put("link_checked_at", checkedAt)
            when (status) {
                ArticlePageFetchStatus.AVAILABLE -> put("link_status", ArticleLinkStatus.AVAILABLE.dbValue)
                ArticlePageFetchStatus.GONE -> put("link_status", ArticleLinkStatus.UNAVAILABLE.dbValue)
                ArticlePageFetchStatus.TEMPORARY_FAILURE,
                ArticlePageFetchStatus.INVALID -> Unit
            }
        }
        writableDatabase.update("articles", values, "link = ?", arrayOf(link))
    }

    fun updateArticleContent(link: String, content: String) {
        if (content.isBlank()) return
        val values = ContentValues().apply {
            put("content_compressed", ArticleContentCompression.compress(content.take(MAX_CONTENT_LENGTH)))
            put("content_coverage", ArticleContentCoverage.WEBPAGE_FULL_TEXT.dbValue)
            put("content_fetch_attempted_at", System.currentTimeMillis())
            put("classification_version", 0)
        }
        writableDatabase.update("articles", values, "link = ?", arrayOf(link))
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
        @Volatile
        private var instance: NewsArchiveDbHelper? = null

        /**
         * Reuse one helper for this database file throughout the app process.
         * Activity and WorkManager execute in the same process by default.
         */
        fun getInstance(context: Context): NewsArchiveDbHelper =
            instance ?: synchronized(this) {
                instance ?: NewsArchiveDbHelper(context.applicationContext).also { instance = it }
            }

        private const val DATABASE_NAME = "atlas_news_archive.db"
        private const val DATABASE_VERSION = 15
        private const val MAX_SQLITE_BIND_PARAMETERS = 400
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_CONTENT_LENGTH = 100_000

        internal fun chunkArticleLinks(links: List<String>): List<List<String>> =
            links.chunked(MAX_SQLITE_BIND_PARAMETERS)
    }
}
