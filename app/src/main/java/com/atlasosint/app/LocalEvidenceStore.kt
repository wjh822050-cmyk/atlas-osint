package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class LocalEvidence(val id: Long, val title: String, val url: String, val savedAt: Long)

/**
 * Local evidence database. Titles and URLs are AES-GCM encrypted; the key is
 * non-exportable and protected by Android Keystore.
 */
class LocalEvidenceStore(context: Context) : SQLiteOpenHelper(context, "atlas_local.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        createEncryptedTable(db, "evidence")
    }

    private fun createEncryptedTable(db: SQLiteDatabase, table: String) {
        db.execSQL("""CREATE TABLE $table (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title_cipher BLOB NOT NULL,
            url_cipher BLOB NOT NULL,
            saved_at INTEGER NOT NULL
        )""".trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) migrateV1ToV2(db)
    }

    /** SQLiteOpenHelper wraps this migration in a transaction; failure rolls it back. */
    private fun migrateV1ToV2(db: SQLiteDatabase) {
        createEncryptedTable(db, "evidence_v2")
        db.query("evidence", arrayOf("id", "title", "url", "saved_at"), null, null, null, null, null)
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val values = ContentValues().apply {
                        put("id", cursor.getLong(0))
                        put("title_cipher", EvidenceCrypto.encrypt(cursor.getString(1)))
                        put("url_cipher", EvidenceCrypto.encrypt(cursor.getString(2)))
                        put("saved_at", cursor.getLong(3))
                    }
                    db.insertOrThrow("evidence_v2", null, values)
                }
            }
        db.execSQL("DROP TABLE evidence")
        db.execSQL("ALTER TABLE evidence_v2 RENAME TO evidence")
    }

    fun save(title: String, url: String): Long {
        val values = ContentValues().apply {
            put("title_cipher", EvidenceCrypto.encrypt(title.trim()))
            put("url_cipher", EvidenceCrypto.encrypt(url.trim()))
            put("saved_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("evidence", null, values)
    }

    fun getLatest(limit: Int = 100): List<LocalEvidence> {
        val rows = mutableListOf<LocalEvidence>()
        readableDatabase.query(
            "evidence", arrayOf("id", "title_cipher", "url_cipher", "saved_at"),
            null, null, null, null, "saved_at DESC", limit.coerceIn(1, 2000).toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += LocalEvidence(
                    cursor.getLong(0),
                    EvidenceCrypto.decrypt(cursor.getBlob(1)),
                    EvidenceCrypto.decrypt(cursor.getBlob(2)),
                    cursor.getLong(3)
                )
            }
        }
        return rows
    }
}
