package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class LocalEvidence(val id: Long, val title: String, val url: String, val savedAt: Long)

/** Device-local evidence storage. Offline and persistent across app restarts. */
class LocalEvidenceStore(context: Context, databaseName: String = DATABASE_NAME) : SQLiteOpenHelper(context, databaseName, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE evidence (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            url TEXT NOT NULL,
            saved_at INTEGER NOT NULL
        )""".trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Use explicit migrations in future versions; never silently discard user records.
    }

    @Synchronized
    fun save(title: String, url: String): Long {
        val normalizedTitle = title.trim()
        val normalizedUrl = url.trim()
        require(normalizedTitle.isNotEmpty()) { "Evidence title must not be blank" }
        require(normalizedTitle.length <= MAX_TITLE_LENGTH) { "Evidence title is too long" }
        require(normalizedUrl.length <= MAX_URL_LENGTH) { "Evidence URL is too long" }
        require(EvidenceUrlValidator.isValidHttpUrl(normalizedUrl)) { "Evidence URL must be a valid HTTP(S) URL" }

        val values = ContentValues().apply {
            put("title", normalizedTitle)
            put("url", normalizedUrl)
            put("saved_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("evidence", null, values)
    }

    @Synchronized
    fun getLatest(limit: Int = DEFAULT_QUERY_LIMIT): List<LocalEvidence> {
        require(limit in 1..MAX_QUERY_LIMIT) { "Query limit must be between 1 and $MAX_QUERY_LIMIT" }
        val rows = mutableListOf<LocalEvidence>()
        readableDatabase.query(
            "evidence",
            arrayOf("id", "title", "url", "saved_at"),
            null,
            null,
            null,
            null,
            "saved_at DESC, id DESC",
            limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += LocalEvidence(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3))
            }
        }
        return rows
    }

    /** Serialize shutdown with reads and writes so Activity teardown cannot close an active operation. */
    @Synchronized
    override fun close() {
        super.close()
    }

    companion object {
        const val DATABASE_NAME = "atlas_local.db"
        private const val MAX_TITLE_LENGTH = 500
        const val MAX_URL_LENGTH = 2048
        const val DEFAULT_QUERY_LIMIT = 100
        const val MAX_QUERY_LIMIT = 1000
    }
}
