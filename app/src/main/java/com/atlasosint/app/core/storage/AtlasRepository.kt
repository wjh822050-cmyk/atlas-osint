package com.atlasosint.app.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.AccessStatus
import com.atlasosint.app.core.model.PublicRecord
import com.atlasosint.app.core.model.SourceDescriptor
import com.atlasosint.app.core.model.SourceKind
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Transactional persistence for source registry, records, provenance, and run history. */
class AtlasRepository(context: Context) {
    private val helper = AtlasDatabase(context)
    fun upsertSource(source: SourceDescriptor, now: Instant = Instant.now()) {
        val db = helper.writableDatabase; db.beginTransaction()
        try {
            val createdAt = db.rawQuery("SELECT created_at FROM sources WHERE id = ?", arrayOf(source.id)).use { if (it.moveToFirst()) it.getLong(0) else null }
            val values = ContentValues().apply {
                put("id", source.id); put("name", source.name); put("canonical_url", source.canonicalUrl)
                put("kind", source.kind.name); put("access_status", source.accessStatus.name)
                put("enabled", if (source.enabled) 1 else 0); put("created_at", createdAt ?: now.toEpochMilli()); put("updated_at", now.toEpochMilli())
            }
            if (createdAt == null) db.insertOrThrow("sources", null, values) else db.update("sources", values, "id = ?", arrayOf(source.id))
            db.delete("source_languages", "source_id = ?", arrayOf(source.id))
            source.languages.forEach { language -> db.insertOrThrow("source_languages", null, ContentValues().apply { put("source_id", source.id); put("language_tag", language) }) }
            db.delete("source_access_methods", "source_id = ?", arrayOf(source.id))
            source.accessMethods.forEach { method -> db.insertOrThrow("source_access_methods", null, ContentValues().apply { put("source_id", source.id); put("access_method", method.name) }) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun getSources(enabledOnly: Boolean = false): List<SourceDescriptor> {
        val db = helper.readableDatabase
        return db.query("sources", null, if (enabledOnly) "enabled = 1" else null, null, null, null, "name COLLATE NOCASE ASC").use { c -> buildList { while (c.moveToNext()) add(c.toSourceDescriptor(db)) } }
    }
    fun setSourceEnabled(sourceId: String, enabled: Boolean, now: Instant = Instant.now()): Boolean {
        val values = ContentValues().apply { put("enabled", if (enabled) 1 else 0); put("updated_at", now.toEpochMilli()) }
        return helper.writableDatabase.update("sources", values, "id = ?", arrayOf(sourceId)) == 1
    }
    fun startCollectionRun(sourceId: String, connectorId: String, startedAt: Instant = Instant.now()): CollectionRun {
        val run = CollectionRun(UUID.randomUUID().toString(), sourceId, connectorId, CollectionRunStatus.RUNNING, startedAt)
        helper.writableDatabase.insertOrThrow("collection_runs", null, run.toContentValues()); return run
    }
    fun finishCollectionRun(runId: String, status: CollectionRunStatus, itemsSeen: Int, itemsSaved: Int, nextCursor: String? = null, errorMessage: String? = null, finishedAt: Instant = Instant.now()): Boolean {
        require(status != CollectionRunStatus.RUNNING); require(itemsSeen >= 0 && itemsSaved in 0..itemsSeen)
        val values = ContentValues().apply { put("status", status.name); put("finished_at", finishedAt.toEpochMilli()); put("items_seen", itemsSeen); put("items_saved", itemsSaved); put("next_cursor", nextCursor); put("error_message", errorMessage) }
        return helper.writableDatabase.update("collection_runs", values, "id = ? AND status = ?", arrayOf(runId, CollectionRunStatus.RUNNING.name)) == 1
    }
    /** Stores one normalized record and one source observation; duplicate observations are ignored. */
    fun saveRecords(records: List<PublicRecord>): Int {
        if (records.isEmpty()) return 0
        val db = helper.writableDatabase; var saved = 0; db.beginTransaction()
        try {
            records.forEach { record ->
                val hash = record.contentHash?.takeIf { it.isNotBlank() } ?: record.stableContentHash()
                val recordId = "sha256:$hash"
                db.insertWithOnConflict("records", null, ContentValues().apply {
                    put("id", recordId); put("content_hash", hash); put("title", record.title); put("text_content", record.text)
                    put("media_urls", JSONArray(record.mediaUrls).toString()); put("content_type", record.contentType.name); put("created_at", record.collectedAt.toEpochMilli())
                }, SQLiteDatabase.CONFLICT_IGNORE)
                val raw = record.rawPayload
                val rawHash = sha256(raw ?: "$hash|${record.canonicalUrl}")
                val provenanceId = sha256("${record.sourceId}|${record.canonicalUrl}|$rawHash")
                val inserted = db.insertWithOnConflict("record_provenance", null, ContentValues().apply {
                    put("id", provenanceId); put("record_id", recordId); put("source_id", record.sourceId); put("canonical_url", record.canonicalUrl)
                    put("language_tag", record.languageTag); put("published_at", record.publishedAt?.toEpochMilli()); put("collected_at", record.collectedAt.toEpochMilli())
                    put("raw_payload", raw); put("raw_hash", rawHash); put("metadata_json", JSONObject(record.metadata).toString())
                }, SQLiteDatabase.CONFLICT_IGNORE)
                if (inserted != -1L) saved++
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return saved
    }
    fun getRecentCollectionRuns(limit: Int = 100): List<CollectionRun> {
        require(limit in 1..10_000)
        return helper.readableDatabase.query("collection_runs", null, null, null, null, null, "started_at DESC", limit.toString()).use { c -> buildList { while (c.moveToNext()) add(c.toCollectionRun()) } }
    }
    fun close() = helper.close()
    private fun PublicRecord.stableContentHash(): String = sha256(listOf(title.orEmpty(), text.orEmpty(), mediaUrls.sorted().joinToString("\n")).joinToString("\u0000"))
    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun Cursor.toSourceDescriptor(db: SQLiteDatabase): SourceDescriptor {
        val id = getString(getColumnIndexOrThrow("id"))
        val languages = db.rawQuery("SELECT language_tag FROM source_languages WHERE source_id = ? ORDER BY language_tag", arrayOf(id)).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        val methods = db.rawQuery("SELECT access_method FROM source_access_methods WHERE source_id = ? ORDER BY access_method", arrayOf(id)).use { c -> buildSet { while (c.moveToNext()) add(AccessMethod.valueOf(c.getString(0))) } }
        return SourceDescriptor(id, getString(getColumnIndexOrThrow("name")), getString(getColumnIndexOrThrow("canonical_url")), SourceKind.valueOf(getString(getColumnIndexOrThrow("kind"))), languages, methods, AccessStatus.valueOf(getString(getColumnIndexOrThrow("access_status"))), getInt(getColumnIndexOrThrow("enabled")) == 1)
    }
    private fun CollectionRun.toContentValues() = ContentValues().apply {
        put("id", id); put("source_id", sourceId); put("connector_id", connectorId); put("status", status.name); put("started_at", startedAt.toEpochMilli())
        put("finished_at", finishedAt?.toEpochMilli()); put("items_seen", itemsSeen); put("items_saved", itemsSaved); put("next_cursor", nextCursor); put("error_message", errorMessage)
    }
    private fun Cursor.toCollectionRun() = CollectionRun(getString(getColumnIndexOrThrow("id")), getString(getColumnIndexOrThrow("source_id")), getString(getColumnIndexOrThrow("connector_id")), CollectionRunStatus.valueOf(getString(getColumnIndexOrThrow("status"))), Instant.ofEpochMilli(getLong(getColumnIndexOrThrow("started_at"))), getColumnIndex("finished_at").let { if (isNull(it)) null else Instant.ofEpochMilli(getLong(it)) }, getInt(getColumnIndexOrThrow("items_seen")), getInt(getColumnIndexOrThrow("items_saved")), getString(getColumnIndexOrThrow("next_cursor")), getString(getColumnIndexOrThrow("error_message")))
}
