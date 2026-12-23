package com.atlasosint.app.core.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Durable local store for source metadata and collection execution history.
 *
 * Raw article/document payload storage is intentionally a separate next stage;
 * this database records source registry and collection-run state first.
 */
internal class AtlasDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sources (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                canonical_url TEXT NOT NULL UNIQUE,
                kind TEXT NOT NULL,
                access_status TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE source_languages (
                source_id TEXT NOT NULL,
                language_tag TEXT NOT NULL,
                PRIMARY KEY (source_id, language_tag),
                FOREIGN KEY (source_id) REFERENCES sources(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE source_access_methods (
                source_id TEXT NOT NULL,
                access_method TEXT NOT NULL,
                PRIMARY KEY (source_id, access_method),
                FOREIGN KEY (source_id) REFERENCES sources(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE collection_runs (
                id TEXT PRIMARY KEY NOT NULL,
                source_id TEXT NOT NULL,
                connector_id TEXT NOT NULL,
                status TEXT NOT NULL,
                started_at INTEGER NOT NULL,
                finished_at INTEGER,
                items_seen INTEGER NOT NULL DEFAULT 0,
                items_saved INTEGER NOT NULL DEFAULT 0,
                next_cursor TEXT,
                error_message TEXT,
                FOREIGN KEY (source_id) REFERENCES sources(id) ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_sources_enabled ON sources(enabled)")
        db.execSQL("CREATE INDEX index_runs_source_started ON collection_runs(source_id, started_at DESC)")
        db.execSQL("CREATE INDEX index_runs_status ON collection_runs(status)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versioned migrations are added alongside each future schema change.
        // Never silently drop source or collection history.
        throw IllegalStateException("No migration path from database version $oldVersion to $newVersion")
    }

    companion object {
        private const val DATABASE_NAME = "atlas_osint_core.db"
        private const val DATABASE_VERSION = 1
    }
}
