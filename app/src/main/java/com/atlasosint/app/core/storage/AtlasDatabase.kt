package com.atlasosint.app.core.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Durable local store for source metadata, collection history, records, and provenance. */
internal class AtlasDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {
    override fun onConfigure(db: SQLiteDatabase) { super.onConfigure(db); db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db: SQLiteDatabase) { createSourceTables(db); createRecordTables(db) }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        var version = oldVersion
        if (version < 2) { createRecordTables(db); version = 2 }
        if (version != newVersion) throw IllegalStateException("No migration path from database version $oldVersion to $newVersion")
    }
    private fun createSourceTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE sources (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, canonical_url TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, access_status TEXT NOT NULL, enabled INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE source_languages (source_id TEXT NOT NULL, language_tag TEXT NOT NULL, PRIMARY KEY(source_id, language_tag), FOREIGN KEY(source_id) REFERENCES sources(id) ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE source_access_methods (source_id TEXT NOT NULL, access_method TEXT NOT NULL, PRIMARY KEY(source_id, access_method), FOREIGN KEY(source_id) REFERENCES sources(id) ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE collection_runs (id TEXT PRIMARY KEY NOT NULL, source_id TEXT NOT NULL, connector_id TEXT NOT NULL, status TEXT NOT NULL, started_at INTEGER NOT NULL, finished_at INTEGER, items_seen INTEGER NOT NULL DEFAULT 0, items_saved INTEGER NOT NULL DEFAULT 0, next_cursor TEXT, error_message TEXT, FOREIGN KEY(source_id) REFERENCES sources(id) ON DELETE RESTRICT)""")
        db.execSQL("CREATE INDEX index_sources_enabled ON sources(enabled)")
        db.execSQL("CREATE INDEX index_runs_source_started ON collection_runs(source_id, started_at DESC)")
        db.execSQL("CREATE INDEX index_runs_status ON collection_runs(status)")
    }
    private fun createRecordTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE records (id TEXT PRIMARY KEY NOT NULL, content_hash TEXT NOT NULL UNIQUE, title TEXT, text_content TEXT, media_urls TEXT NOT NULL, content_type TEXT NOT NULL, created_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE record_provenance (id TEXT PRIMARY KEY NOT NULL, record_id TEXT NOT NULL, source_id TEXT NOT NULL, canonical_url TEXT NOT NULL, language_tag TEXT, published_at INTEGER, collected_at INTEGER NOT NULL, raw_payload TEXT, raw_hash TEXT NOT NULL, metadata_json TEXT NOT NULL, UNIQUE(source_id, canonical_url, raw_hash), FOREIGN KEY(record_id) REFERENCES records(id) ON DELETE CASCADE, FOREIGN KEY(source_id) REFERENCES sources(id) ON DELETE RESTRICT)""")
        db.execSQL("CREATE INDEX index_records_created ON records(created_at DESC)")
        db.execSQL("CREATE INDEX index_provenance_record ON record_provenance(record_id)")
        db.execSQL("CREATE INDEX index_provenance_source_collected ON record_provenance(source_id, collected_at DESC)")
    }
    companion object { private const val DATABASE_NAME = "atlas_osint_core.db"; private const val DATABASE_VERSION = 2 }
}
