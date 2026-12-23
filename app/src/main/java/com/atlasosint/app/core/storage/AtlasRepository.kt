package com.atlasosint.app.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.AccessStatus
import com.atlasosint.app.core.model.SourceDescriptor
import com.atlasosint.app.core.model.SourceKind
import java.time.Instant
import java.util.UUID

/** Transactional persistence for the source registry and collection-run ledger. */
class AtlasRepository(context: Context) {
    private val helper = AtlasDatabase(context)

    fun upsertSource(source: SourceDescriptor, now: Instant = Instant.now()) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val existingCreatedAt = db.rawQuery(
                "SELECT created_at FROM sources WHERE id = ?",
                arrayOf(source.id)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

            val values = ContentValues().apply {
                put("id", source.id)
                put("name", source.name)
                put("canonical_url", source.canonicalUrl)
                put("kind", source.kind.name)
                put("access_status", source.accessStatus.name)
                put("enabled", if (source.enabled) 1 else 0)
                put("created_at", existingCreatedAt ?: now.toEpochMilli())
                put("updated_at", now.toEpochMilli())
            }
            if (existingCreatedAt == null) {
                db.insertOrThrow("sources", null, values)
            } else {
                // UPDATE avoids SQLite REPLACE's delete+insert behavior, which would
                // otherwise conflict with collection_runs' restrictive foreign key.
                db.update("sources", values, "id = ?", arrayOf(source.id))
            }

            db.delete("source_languages", "source_id = ?", arrayOf(source.id))
            source.languages.forEach { language ->
                db.insertOrThrow("source_languages", null, ContentValues().apply {
                    put("source_id", source.id)
                    put("language_tag", language)
                })
            }

            db.delete("source_access_methods", "source_id = ?", arrayOf(source.id))
            source.accessMethods.forEach { method ->
                db.insertOrThrow("source_access_methods", null, ContentValues().apply {
                    put("source_id", source.id)
                    put("access_method", method.name)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getSources(enabledOnly: Boolean = false): List<SourceDescriptor> {
        val db = helper.readableDatabase
        val selection = if (enabledOnly) "enabled = 1" else null
        return db.query("sources", null, selection, null, null, null, "name COLLATE NOCASE ASC")
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toSourceDescriptor(db)) } }
    }

    fun setSourceEnabled(sourceId: String, enabled: Boolean, now: Instant = Instant.now()): Boolean {
        val values = ContentValues().apply {
            put("enabled", if (enabled) 1 else 0)
            put("updated_at", now.toEpochMilli())
        }
        return helper.writableDatabase.update("sources", values, "id = ?", arrayOf(sourceId)) == 1
    }

    fun startCollectionRun(
        sourceId: String,
        connectorId: String,
        startedAt: Instant = Instant.now()
    ): CollectionRun {
        val run = CollectionRun(
            id = UUID.randomUUID().toString(),
            sourceId = sourceId,
            connectorId = connectorId,
            status = CollectionRunStatus.RUNNING,
            startedAt = startedAt
        )
        helper.writableDatabase.insertOrThrow("collection_runs", null, run.toContentValues())
        return run
    }

    fun finishCollectionRun(
        runId: String,
        status: CollectionRunStatus,
        itemsSeen: Int,
        itemsSaved: Int,
        nextCursor: String? = null,
        errorMessage: String? = null,
        finishedAt: Instant = Instant.now()
    ): Boolean {
        require(status != CollectionRunStatus.RUNNING) { "A finished run cannot remain RUNNING" }
        require(itemsSeen >= 0 && itemsSaved in 0..itemsSeen)
        val values = ContentValues().apply {
            put("status", status.name)
            put("finished_at", finishedAt.toEpochMilli())
            put("items_seen", itemsSeen)
            put("items_saved", itemsSaved)
            put("next_cursor", nextCursor)
            put("error_message", errorMessage)
        }
        return helper.writableDatabase.update(
            "collection_runs",
            values,
            "id = ? AND status = ?",
            arrayOf(runId, CollectionRunStatus.RUNNING.name)
        ) == 1
    }

    fun getRecentCollectionRuns(limit: Int = 100): List<CollectionRun> {
        require(limit in 1..10_000)
        return helper.readableDatabase.query(
            "collection_runs", null, null, null, null, null,
            "started_at DESC", limit.toString()
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toCollectionRun()) } }
    }

    fun close() = helper.close()

    private fun Cursor.toSourceDescriptor(db: SQLiteDatabase): SourceDescriptor {
        val id = getString(getColumnIndexOrThrow("id"))
        val languages = db.rawQuery(
            "SELECT language_tag FROM source_languages WHERE source_id = ? ORDER BY language_tag",
            arrayOf(id)
        ).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        val methods = db.rawQuery(
            "SELECT access_method FROM source_access_methods WHERE source_id = ? ORDER BY access_method",
            arrayOf(id)
        ).use { c -> buildSet { while (c.moveToNext()) add(AccessMethod.valueOf(c.getString(0))) } }
        return SourceDescriptor(
            id = id,
            name = getString(getColumnIndexOrThrow("name")),
            canonicalUrl = getString(getColumnIndexOrThrow("canonical_url")),
            kind = SourceKind.valueOf(getString(getColumnIndexOrThrow("kind"))),
            languages = languages,
            accessMethods = methods,
            accessStatus = AccessStatus.valueOf(getString(getColumnIndexOrThrow("access_status"))),
            enabled = getInt(getColumnIndexOrThrow("enabled")) == 1
        )
    }

    private fun CollectionRun.toContentValues() = ContentValues().apply {
        put("id", id)
        put("source_id", sourceId)
        put("connector_id", connectorId)
        put("status", status.name)
        put("started_at", startedAt.toEpochMilli())
        put("finished_at", finishedAt?.toEpochMilli())
        put("items_seen", itemsSeen)
        put("items_saved", itemsSaved)
        put("next_cursor", nextCursor)
        put("error_message", errorMessage)
    }

    private fun Cursor.toCollectionRun() = CollectionRun(
        id = getString(getColumnIndexOrThrow("id")),
        sourceId = getString(getColumnIndexOrThrow("source_id")),
        connectorId = getString(getColumnIndexOrThrow("connector_id")),
        status = CollectionRunStatus.valueOf(getString(getColumnIndexOrThrow("status"))),
        startedAt = Instant.ofEpochMilli(getLong(getColumnIndexOrThrow("started_at"))),
        finishedAt = getColumnIndex("finished_at").let { if (isNull(it)) null else Instant.ofEpochMilli(getLong(it)) },
        itemsSeen = getInt(getColumnIndexOrThrow("items_seen")),
        itemsSaved = getInt(getColumnIndexOrThrow("items_saved")),
        nextCursor = getString(getColumnIndexOrThrow("next_cursor")),
        errorMessage = getString(getColumnIndexOrThrow("error_message"))
    )
}
