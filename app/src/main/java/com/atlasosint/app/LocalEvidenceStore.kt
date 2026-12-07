package com.atlasosint.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.util.UUID

data class LocalEvidence(
    val id: String,
    val title: String,
    val url: String,
    val sourceName: String?,
    val sourceType: String,
    val publishedAt: String?,
    val collectedAt: String?,
    val createdAt: Long,
    val excerpt: String?,
    val contentHash: String?
)

data class LocalEntity(
    val id: String,
    val name: String,
    val entityType: String,
    val canonicalKey: String,
    val description: String?,
    val createdAt: Long
)

data class LocalEntityMention(
    val id: String,
    val evidenceId: String,
    val entityId: String,
    val context: String?
)

internal data class BackupEvidenceRow(
    val id: String,
    val title: String,
    val url: String,
    val sourceName: String?,
    val sourceType: String,
    val publishedAt: String?,
    val collectedAt: String?,
    val createdAt: Long,
    val excerpt: String?,
    val contentHash: String?
)
internal data class BackupEntityRow(
    val id: String,
    val name: String,
    val entityType: String,
    val canonicalKey: String,
    val description: String?,
    val createdAt: Long
)
internal data class BackupMentionRow(
    val id: String,
    val evidenceId: String,
    val entityId: String,
    val context: String?
)
internal data class LocalBackupSnapshot(
    val evidence: List<BackupEvidenceRow>,
    val entities: List<BackupEntityRow>,
    val mentions: List<BackupMentionRow>
)

/** Device-local data storage. Core records remain available without a network connection. */
class LocalEvidenceStore(
    context: Context,
    databaseName: String = DATABASE_NAME
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createEvidenceTable(db)
        createEntityTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2 && newVersion >= 2) migrateVersion1To2(db)
        if (oldVersion < 3 && newVersion >= 3) createEntityTables(db)
    }

    private fun createEvidenceTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE evidence (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                record_id TEXT NOT NULL UNIQUE,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                source_name TEXT,
                source_type TEXT NOT NULL DEFAULT 'web',
                published_at TEXT,
                collected_at TEXT,
                created_at INTEGER NOT NULL,
                excerpt TEXT,
                content_hash TEXT,
                saved_at INTEGER NOT NULL
            )""".trimIndent()
        )
    }

    private fun createEntityTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS entities (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entity_id TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                entity_type TEXT NOT NULL,
                canonical_key TEXT NOT NULL UNIQUE,
                description TEXT,
                created_at INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS entity_mentions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mention_id TEXT NOT NULL UNIQUE,
                evidence_id TEXT NOT NULL,
                entity_id TEXT NOT NULL,
                context TEXT,
                FOREIGN KEY(evidence_id) REFERENCES evidence(record_id) ON DELETE CASCADE,
                FOREIGN KEY(entity_id) REFERENCES entities(entity_id) ON DELETE CASCADE,
                UNIQUE(evidence_id, entity_id)
            )""".trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_entity_mentions_evidence_id ON entity_mentions(evidence_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_entity_mentions_entity_id ON entity_mentions(entity_id)"
        )
    }

    /** SQLiteOpenHelper runs this schema upgrade transactionally and preserves legacy rows. */
    private fun migrateVersion1To2(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE evidence ADD COLUMN record_id TEXT")
        db.execSQL("ALTER TABLE evidence ADD COLUMN source_name TEXT")
        db.execSQL("ALTER TABLE evidence ADD COLUMN source_type TEXT NOT NULL DEFAULT 'web'")
        db.execSQL("ALTER TABLE evidence ADD COLUMN published_at TEXT")
        db.execSQL("ALTER TABLE evidence ADD COLUMN collected_at TEXT")
        db.execSQL("ALTER TABLE evidence ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE evidence ADD COLUMN excerpt TEXT")
        db.execSQL("ALTER TABLE evidence ADD COLUMN content_hash TEXT")

        val legacyRows = mutableListOf<Pair<Long, Long>>()
        db.query("evidence", arrayOf("id", "saved_at"), null, null, null, null, "id ASC").use { cursor ->
            while (cursor.moveToNext()) legacyRows += cursor.getLong(0) to cursor.getLong(1)
        }
        legacyRows.forEach { (rowId, savedAt) ->
            val values = ContentValues().apply {
                put("record_id", UUID.randomUUID().toString())
                put("created_at", savedAt)
            }
            db.update("evidence", values, "id = ?", arrayOf(rowId.toString()))
        }
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_evidence_record_id ON evidence(record_id)"
        )
    }

    @Synchronized
    fun save(
        title: String,
        url: String,
        sourceName: String? = null,
        sourceType: String = SOURCE_TYPE_WEB,
        publishedAt: String? = null,
        collectedAt: String? = null,
        excerpt: String? = null,
        contentHash: String? = null
    ): String {
        val normalized = validateEvidence(
            title, url, sourceName, sourceType, publishedAt, collectedAt, excerpt, contentHash
        )
        val now = System.currentTimeMillis()
        val recordId = UUID.randomUUID().toString()
        val values = ContentValues().apply {
            put("record_id", recordId)
            putEvidenceFields(normalized, now)
        }
        writableDatabase.insertOrThrow("evidence", null, values)
        return recordId
    }

    /** Save a provider result once per original URL; returns its ID and whether it was inserted. */
    @Synchronized
    fun saveIfAbsent(
        title: String,
        url: String,
        sourceName: String,
        sourceType: String,
        publishedAt: String?,
        collectedAt: String,
        excerpt: String?,
        contentHash: String?
    ): Pair<String, Boolean> {
        val normalizedUrl = url.trim()
        readableDatabase.query(
            "evidence",
            arrayOf("record_id"),
            "url = ?",
            arrayOf(normalizedUrl),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0) to false
        }
        return save(
            title = title,
            url = normalizedUrl,
            sourceName = sourceName,
            sourceType = sourceType,
            publishedAt = publishedAt,
            collectedAt = collectedAt,
            excerpt = excerpt,
            contentHash = contentHash
        ) to true
    }

    @Synchronized
    fun updateEvidence(
        id: String,
        title: String,
        url: String,
        sourceName: String? = null,
        sourceType: String = SOURCE_TYPE_WEB,
        publishedAt: String? = null,
        collectedAt: String? = null,
        excerpt: String? = null,
        contentHash: String? = null
    ): Boolean {
        val recordId = normalizeUuid(id, "Evidence ID")
        val normalized = validateEvidence(
            title, url, sourceName, sourceType, publishedAt, collectedAt, excerpt, contentHash
        )
        return writableDatabase.update(
            "evidence",
            ContentValues().apply { putEvidenceFields(normalized, null) },
            "record_id = ?",
            arrayOf(recordId)
        ) > 0
    }

    @Synchronized
    fun deleteEvidence(evidenceId: String): Boolean {
        val normalizedEvidenceId = normalizeUuid(evidenceId, "Evidence ID")
        return writableDatabase.delete("evidence", "record_id = ?", arrayOf(normalizedEvidenceId)) > 0
    }

    @Synchronized
    fun searchEvidence(
        query: String,
        sourceType: String? = null,
        limit: Int = DEFAULT_QUERY_LIMIT
    ): List<LocalEvidence> {
        require(limit in 1..MAX_QUERY_LIMIT) { "Query limit is out of range" }
        val normalizedQuery = query.trim()
        val normalizedType = sourceType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        require(normalizedType == null || normalizedType in SOURCE_TYPES) {
            "Evidence source type is not supported"
        }
        if (normalizedQuery.isEmpty() && normalizedType == null) return getLatest(limit)

        val escapedQuery = normalizedQuery
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val selectionParts = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (normalizedQuery.isNotEmpty()) {
            selectionParts += "(title LIKE ? ESCAPE '\\' OR url LIKE ? ESCAPE '\\' OR COALESCE(source_name, '') LIKE ? ESCAPE '\\' OR COALESCE(excerpt, '') LIKE ? ESCAPE '\\')"
            repeat(4) { args += "%$escapedQuery%" }
        }
        if (normalizedType != null) {
            selectionParts += "source_type = ?"
            args += normalizedType
        }
        return queryEvidence(selectionParts.joinToString(" AND "), args.toTypedArray(), limit)
    }

    @Synchronized
    fun getLatest(limit: Int = DEFAULT_QUERY_LIMIT): List<LocalEvidence> {
        require(limit in 1..MAX_QUERY_LIMIT) {
            "Query limit must be between 1 and " + MAX_QUERY_LIMIT
        }
        return queryEvidence(null, null, limit)
    }

    private fun queryEvidence(
        selection: String?,
        selectionArgs: Array<String>?,
        limit: Int
    ): List<LocalEvidence> {
        val rows = mutableListOf<LocalEvidence>()
        readableDatabase.query(
            "evidence", EVIDENCE_COLUMNS, selection, selectionArgs,
            null, null, "created_at DESC, id DESC", limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) rows += cursor.toLocalEvidence()
        }
        return rows
    }

    @Synchronized
    fun saveEntity(
        name: String,
        entityType: String,
        canonicalKey: String,
        description: String? = null
    ): String {
        val normalizedName = name.trim()
        val normalizedType = entityType.trim().lowercase()
        val normalizedKey = canonicalKey.trim()
        val normalizedDescription = description?.trim()?.takeIf { it.isNotEmpty() }

        require(normalizedName.isNotEmpty() && normalizedName.length <= MAX_ENTITY_NAME_LENGTH) {
            "Entity name must contain 1 to 300 characters"
        }
        require(normalizedType in ENTITY_TYPES) { "Entity type is not supported" }
        require(normalizedKey.isNotEmpty() && normalizedKey.length <= MAX_CANONICAL_KEY_LENGTH) {
            "Entity canonical key must contain 1 to 400 characters"
        }
        require(normalizedDescription == null || normalizedDescription.length <= MAX_ENTITY_DESCRIPTION_LENGTH) {
            "Entity description is too long"
        }

        val entityId = UUID.randomUUID().toString()
        val values = ContentValues().apply {
            put("entity_id", entityId)
            put("name", normalizedName)
            put("entity_type", normalizedType)
            put("canonical_key", normalizedKey)
            if (normalizedDescription == null) putNull("description") else put("description", normalizedDescription)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertOrThrow("entities", null, values)
        return entityId
    }

    @Synchronized
    fun getEntities(limit: Int = DEFAULT_QUERY_LIMIT): List<LocalEntity> {
        require(limit in 1..MAX_QUERY_LIMIT) { "Query limit is out of range" }
        val rows = mutableListOf<LocalEntity>()
        readableDatabase.query(
            "entities",
            arrayOf("entity_id", "name", "entity_type", "canonical_key", "description", "created_at"),
            null, null, null, null, "name ASC, entity_id ASC", limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += LocalEntity(
                    id = cursor.getString(0),
                    name = cursor.getString(1),
                    entityType = cursor.getString(2),
                    canonicalKey = cursor.getString(3),
                    description = if (cursor.isNull(4)) null else cursor.getString(4),
                    createdAt = cursor.getLong(5)
                )
            }
        }
        return rows
    }

    @Synchronized
    fun linkEntityMention(evidenceId: String, entityId: String, context: String? = null): String {
        val normalizedEvidenceId = normalizeUuid(evidenceId, "Evidence ID")
        val normalizedEntityId = normalizeUuid(entityId, "Entity ID")
        val normalizedContext = context?.trim()?.takeIf { it.isNotEmpty() }
        require(normalizedContext == null || normalizedContext.length <= MAX_MENTION_CONTEXT_LENGTH) {
            "Entity mention context is too long"
        }
        val mentionId = UUID.randomUUID().toString()
        val values = ContentValues().apply {
            put("mention_id", mentionId)
            put("evidence_id", normalizedEvidenceId)
            put("entity_id", normalizedEntityId)
            if (normalizedContext == null) putNull("context") else put("context", normalizedContext)
        }
        writableDatabase.insertOrThrow("entity_mentions", null, values)
        return mentionId
    }

    @Synchronized
    fun getMentionsForEvidence(evidenceId: String): List<LocalEntityMention> {
        val normalizedEvidenceId = normalizeUuid(evidenceId, "Evidence ID")
        val rows = mutableListOf<LocalEntityMention>()
        readableDatabase.query(
            "entity_mentions", arrayOf("mention_id", "evidence_id", "entity_id", "context"),
            "evidence_id = ?", arrayOf(normalizedEvidenceId), null, null, "mention_id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += LocalEntityMention(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    if (cursor.isNull(3)) null else cursor.getString(3)
                )
            }
        }
        return rows
    }

    @Synchronized
    internal fun createBackupSnapshot(): LocalBackupSnapshot {
        val db = readableDatabase
        val evidence = mutableListOf<BackupEvidenceRow>()
        db.query("evidence", EVIDENCE_COLUMNS, null, null, null, null, "record_id ASC").use { cursor ->
            while (cursor.moveToNext()) {
                val row = cursor.toLocalEvidence()
                evidence += BackupEvidenceRow(
                    row.id, row.title, row.url, row.sourceName, row.sourceType,
                    row.publishedAt, row.collectedAt, row.createdAt, row.excerpt, row.contentHash
                )
            }
        }
        val entities = mutableListOf<BackupEntityRow>()
        db.query(
            "entities",
            arrayOf("entity_id", "name", "entity_type", "canonical_key", "description", "created_at"),
            null, null, null, null, "entity_id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                entities += BackupEntityRow(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), if (cursor.isNull(4)) null else cursor.getString(4),
                    cursor.getLong(5)
                )
            }
        }
        val mentions = mutableListOf<BackupMentionRow>()
        db.query(
            "entity_mentions", arrayOf("mention_id", "evidence_id", "entity_id", "context"),
            null, null, null, null, "mention_id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                mentions += BackupMentionRow(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    if (cursor.isNull(3)) null else cursor.getString(3)
                )
            }
        }
        return LocalBackupSnapshot(evidence, entities, mentions)
    }

    /** Restore is a single SQLite transaction; validation happens before this method is called. */
    @Synchronized
    internal fun restoreBackupSnapshot(snapshot: LocalBackupSnapshot) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entity_mentions", null, null)
            db.delete("evidence", null, null)
            db.delete("entities", null, null)
            snapshot.evidence.forEach { row ->
                val values = ContentValues().apply {
                    put("record_id", row.id)
                    put("title", row.title)
                    put("url", row.url)
                    if (row.sourceName == null) putNull("source_name") else put("source_name", row.sourceName)
                    put("source_type", row.sourceType)
                    if (row.publishedAt == null) putNull("published_at") else put("published_at", row.publishedAt)
                    if (row.collectedAt == null) putNull("collected_at") else put("collected_at", row.collectedAt)
                    put("created_at", row.createdAt)
                    if (row.excerpt == null) putNull("excerpt") else put("excerpt", row.excerpt)
                    if (row.contentHash == null) putNull("content_hash") else put("content_hash", row.contentHash)
                    put("saved_at", row.createdAt)
                }
                db.insertOrThrow("evidence", null, values)
            }
            snapshot.entities.forEach { row ->
                val values = ContentValues().apply {
                    put("entity_id", row.id)
                    put("name", row.name)
                    put("entity_type", row.entityType)
                    put("canonical_key", row.canonicalKey)
                    if (row.description == null) putNull("description") else put("description", row.description)
                    put("created_at", row.createdAt)
                }
                db.insertOrThrow("entities", null, values)
            }
            snapshot.mentions.forEach { row ->
                val values = ContentValues().apply {
                    put("mention_id", row.id)
                    put("evidence_id", row.evidenceId)
                    put("entity_id", row.entityId)
                    if (row.context == null) putNull("context") else put("context", row.context)
                }
                db.insertOrThrow("entity_mentions", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private data class NormalizedEvidence(
        val title: String, val url: String, val sourceName: String?, val sourceType: String,
        val publishedAt: String?, val collectedAt: String?, val excerpt: String?, val contentHash: String?
    )

    private fun validateEvidence(
        title: String, url: String, sourceName: String?, sourceType: String,
        publishedAt: String?, collectedAt: String?, excerpt: String?, contentHash: String?
    ): NormalizedEvidence {
        val normalizedTitle = title.trim()
        val normalizedUrl = url.trim()
        val normalizedSourceName = sourceName?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedType = sourceType.trim().lowercase()
        val normalizedPublished = publishedAt?.trim()
        val normalizedCollected = collectedAt?.trim()
        val normalizedExcerpt = excerpt?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedHash = contentHash?.trim()?.lowercase()

        require(normalizedTitle.isNotEmpty() && normalizedTitle.length <= MAX_TITLE_LENGTH) {
            "Evidence title must contain 1 to 500 characters"
        }
        require(normalizedUrl.length <= MAX_URL_LENGTH && EvidenceUrlValidator.isValidHttpUrl(normalizedUrl)) {
            "Evidence URL must be a valid HTTP(S) URL no longer than 2048 characters"
        }
        require(normalizedSourceName == null || normalizedSourceName.length <= MAX_SOURCE_NAME_LENGTH) {
            "Evidence source name is too long"
        }
        require(normalizedType in SOURCE_TYPES) { "Evidence source type is not supported" }
        require(normalizedPublished == null || isUtcTimestamp(normalizedPublished)) {
            "Published time must be a valid UTC ISO 8601 timestamp"
        }
        require(normalizedCollected == null || isUtcTimestamp(normalizedCollected)) {
            "Collected time must be a valid UTC ISO 8601 timestamp"
        }
        require(normalizedExcerpt == null || normalizedExcerpt.length <= MAX_EXCERPT_LENGTH) {
            "Evidence excerpt is too long"
        }
        require(normalizedHash == null || CONTENT_HASH_PATTERN.matches(normalizedHash)) {
            "Evidence content hash must be a SHA-256 hex digest"
        }
        return NormalizedEvidence(
            normalizedTitle, normalizedUrl, normalizedSourceName, normalizedType,
            normalizedPublished, normalizedCollected, normalizedExcerpt, normalizedHash
        )
    }

    private fun ContentValues.putEvidenceFields(value: NormalizedEvidence, savedAt: Long?) {
        put("title", value.title)
        put("url", value.url)
        if (value.sourceName == null) putNull("source_name") else put("source_name", value.sourceName)
        put("source_type", value.sourceType)
        if (value.publishedAt == null) putNull("published_at") else put("published_at", value.publishedAt)
        if (value.collectedAt == null) putNull("collected_at") else put("collected_at", value.collectedAt)
        if (savedAt != null) {
            put("created_at", savedAt)
            put("saved_at", savedAt)
        }
        if (value.excerpt == null) putNull("excerpt") else put("excerpt", value.excerpt)
        if (value.contentHash == null) putNull("content_hash") else put("content_hash", value.contentHash)
    }

    private fun isUtcTimestamp(value: String): Boolean =
        UTC_TIMESTAMP_PATTERN.matches(value) && runCatching { Instant.parse(value) }.isSuccess

    private fun normalizeUuid(value: String, fieldName: String): String {
        val normalized = runCatching { UUID.fromString(value).toString() }.getOrNull()
        require(normalized != null && normalized.equals(value, ignoreCase = true)) {
            "$fieldName must be a canonical UUID"
        }
        return normalized
    }

    private fun android.database.Cursor.toLocalEvidence() = LocalEvidence(
        id = getString(0),
        title = getString(1),
        url = getString(2),
        sourceName = if (isNull(3)) null else getString(3),
        sourceType = getString(4),
        publishedAt = if (isNull(5)) null else getString(5),
        collectedAt = if (isNull(6)) null else getString(6),
        createdAt = getLong(7),
        excerpt = if (isNull(8)) null else getString(8),
        contentHash = if (isNull(9)) null else getString(9)
    )

    @Synchronized
    override fun close() {
        super.close()
    }

    companion object {
        const val DATABASE_NAME = "atlas_local.db"
        const val MAX_URL_LENGTH = 2048
        const val DEFAULT_QUERY_LIMIT = 100
        const val MAX_QUERY_LIMIT = 1000

        private const val DATABASE_VERSION = 3
        private const val MAX_TITLE_LENGTH = 500
        private const val MAX_SOURCE_NAME_LENGTH = 200
        private const val MAX_EXCERPT_LENGTH = 10000
        private const val MAX_ENTITY_NAME_LENGTH = 300
        private const val MAX_CANONICAL_KEY_LENGTH = 400
        private const val MAX_ENTITY_DESCRIPTION_LENGTH = 10000
        private const val MAX_MENTION_CONTEXT_LENGTH = 10000
        private const val SOURCE_TYPE_WEB = "web"
        private val SOURCE_TYPES = setOf(
            "web", "news", "government", "company", "academic",
            "international_organization", "legal", "other"
        )
        private val ENTITY_TYPES = setOf("person", "company", "organization", "place", "event", "other")
        private val EVIDENCE_COLUMNS = arrayOf(
            "record_id", "title", "url", "source_name", "source_type",
            "published_at", "collected_at", "created_at", "excerpt", "content_hash"
        )
        private val CONTENT_HASH_PATTERN = Regex("^[a-f0-9]{64}$")
        private val UTC_TIMESTAMP_PATTERN =
            Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z$")
    }
}
