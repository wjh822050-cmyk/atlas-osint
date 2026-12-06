package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class LocalEvidence(val id: Long, val title: String, val url: String, val savedAt: Long)

/** Device-local evidence storage. Offline and persistent across app restarts. */
class LocalEvidenceStore(context: Context) : SQLiteOpenHelper(context, "atlas_local.db", null, 1) {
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

    fun save(title: String, url: String): Long {
        val values = ContentValues().apply {
            put("title", title.trim())
            put("url", url.trim())
            put("saved_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("evidence", null, values)
    }

    fun getLatest(limit: Int = 100): List<LocalEvidence> {
        val rows = mutableListOf<LocalEvidence>()
        readableDatabase.query("evidence", arrayOf("id", "title", "url", "saved_at"),
            null, null, null, null, "saved_at DESC", limit.toString()).use { cursor ->
            while (cursor.moveToNext()) {
                rows += LocalEvidence(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3))
            }
        }
        return rows
    }
}
