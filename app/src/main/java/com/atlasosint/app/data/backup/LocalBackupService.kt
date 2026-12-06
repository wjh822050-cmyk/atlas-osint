package com.atlasosint.app.data.backup

import com.atlasosint.app.BackupEntityRow
import com.atlasosint.app.BackupEvidenceRow
import com.atlasosint.app.BackupMentionRow
import com.atlasosint.app.EvidenceUrlValidator
import com.atlasosint.app.LocalBackupSnapshot
import com.atlasosint.app.LocalEvidenceStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Portable, checksum-protected JSON backup. Files are user-managed and are not encrypted. */
class LocalBackupService(private val store: LocalEvidenceStore) {
    fun exportTo(output: OutputStream) {
        val payload = encodeSnapshot(store.createBackupSnapshot())
        val digest = sha256(canonicalJson(payload).toByteArray(StandardCharsets.UTF_8))
        val root = JSONObject()
            .put("format", FORMAT_NAME)
            .put("version", FORMAT_VERSION)
            .put("exported_at", Instant.now().toString())
            .put("payload", payload)
            .put("sha256", digest)
        val encoded = (root.toString() + "\n").toByteArray(StandardCharsets.UTF_8)
        require(encoded.size <= MAX_BACKUP_BYTES) {
            "Backup exceeds the maximum supported size"
        }
        output.write(encoded)
        output.flush()
    }

    fun restoreFrom(input: InputStream) {
        val root = JSONObject(String(readBounded(input), StandardCharsets.UTF_8))
        require(root.getString("format") == FORMAT_NAME) { "Unsupported backup format" }
        require(root.getInt("version") == FORMAT_VERSION) { "Unsupported backup version" }
        val payload = root.getJSONObject("payload")
        val expected = root.getString("sha256")
        val actual = sha256(canonicalJson(payload).toByteArray(StandardCharsets.UTF_8))
        require(MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.US_ASCII),
            actual.toByteArray(StandardCharsets.US_ASCII)
        )) { "Backup checksum mismatch; current data was not changed" }

        val snapshot = decodeSnapshot(payload)
        validateSnapshot(snapshot)
        store.restoreBackupSnapshot(snapshot)
    }

    private fun encodeSnapshot(snapshot: LocalBackupSnapshot): JSONObject {
        val evidence = JSONArray()
        snapshot.evidence.forEach { row ->
            evidence.put(JSONObject()
                .put("id", row.id)
                .put("title", row.title)
                .put("url", row.url)
                .putNullable("source_name", row.sourceName)
                .put("source_type", row.sourceType)
                .putNullable("published_at", row.publishedAt)
                .putNullable("collected_at", row.collectedAt)
                .put("created_at_ms", row.createdAt)
                .putNullable("excerpt", row.excerpt)
                .putNullable("content_hash", row.contentHash))
        }
        val entities = JSONArray()
        snapshot.entities.forEach { row ->
            entities.put(JSONObject()
                .put("id", row.id)
                .put("name", row.name)
                .put("entity_type", row.entityType)
                .put("canonical_key", row.canonicalKey)
                .putNullable("description", row.description)
                .put("created_at_ms", row.createdAt))
        }
        val mentions = JSONArray()
        snapshot.mentions.forEach { row ->
            mentions.put(JSONObject()
                .put("id", row.id)
                .put("evidence_id", row.evidenceId)
                .put("entity_id", row.entityId)
                .putNullable("context", row.context))
        }
        return JSONObject().put("evidence", evidence).put("entities", entities).put("mentions", mentions)
    }

    private fun decodeSnapshot(payload: JSONObject): LocalBackupSnapshot {
        val evidenceArray = payload.getJSONArray("evidence")
        val entitiesArray = payload.getJSONArray("entities")
        val mentionsArray = payload.getJSONArray("mentions")
        require(evidenceArray.length() <= MAX_RECORDS) { "Backup has too many evidence rows" }
        require(entitiesArray.length() <= MAX_RECORDS) { "Backup has too many entity rows" }
        require(mentionsArray.length() <= MAX_RECORDS) { "Backup has too many mention rows" }

        val evidence = (0 until evidenceArray.length()).map { index ->
            val row = evidenceArray.getJSONObject(index)
            BackupEvidenceRow(
                row.getString("id"), row.getString("title"), row.getString("url"),
                row.nullableString("source_name"), row.getString("source_type"),
                row.nullableString("published_at"), row.nullableString("collected_at"),
                row.getLong("created_at_ms"), row.nullableString("excerpt"),
                row.nullableString("content_hash")
            )
        }
        val entities = (0 until entitiesArray.length()).map { index ->
            val row = entitiesArray.getJSONObject(index)
            BackupEntityRow(
                row.getString("id"), row.getString("name"), row.getString("entity_type"),
                row.getString("canonical_key"), row.nullableString("description"),
                row.getLong("created_at_ms")
            )
        }
        val mentions = (0 until mentionsArray.length()).map { index ->
            val row = mentionsArray.getJSONObject(index)
            BackupMentionRow(
                row.getString("id"), row.getString("evidence_id"), row.getString("entity_id"),
                row.nullableString("context")
            )
        }
        return LocalBackupSnapshot(evidence, entities, mentions)
    }

    private fun validateSnapshot(snapshot: LocalBackupSnapshot) {
        val evidenceIds = snapshot.evidence.map { canonicalUuid(it.id) }
        val entityIds = snapshot.entities.map { canonicalUuid(it.id) }
        val mentionIds = snapshot.mentions.map { canonicalUuid(it.id) }
        require(evidenceIds.distinct().size == evidenceIds.size) { "Duplicate evidence IDs in backup" }
        require(entityIds.distinct().size == entityIds.size) { "Duplicate entity IDs in backup" }
        require(mentionIds.distinct().size == mentionIds.size) { "Duplicate mention IDs in backup" }
        require(snapshot.entities.map { it.canonicalKey }.distinct().size == snapshot.entities.size) {
            "Duplicate entity canonical keys in backup"
        }

        val evidenceSet = evidenceIds.toSet()
        val entitySet = entityIds.toSet()
        snapshot.evidence.forEach { row ->
            require(row.title.isNotBlank() && row.title.length <= 500) { "Invalid evidence title in backup" }
            require(row.url.length <= 2048 && EvidenceUrlValidator.isValidHttpUrl(row.url)) {
                "Invalid evidence URL in backup"
            }
            require(row.sourceName == null || row.sourceName.length <= 200) { "Invalid source name in backup" }
            require(row.sourceType in SOURCE_TYPES) { "Invalid source type in backup" }
            require(row.publishedAt == null || isUtcTimestamp(row.publishedAt)) { "Invalid publication time in backup" }
            require(row.collectedAt == null || isUtcTimestamp(row.collectedAt)) { "Invalid collection time in backup" }
            require(row.excerpt == null || row.excerpt.length <= 10000) { "Invalid excerpt in backup" }
            require(row.contentHash == null || CONTENT_HASH_PATTERN.matches(row.contentHash)) {
                "Invalid content hash in backup"
            }
            require(row.createdAt > 0L) { "Invalid evidence creation time in backup" }
        }
        snapshot.entities.forEach { row ->
            require(row.name.isNotBlank() && row.name.length <= 300) { "Invalid entity name in backup" }
            require(row.entityType in ENTITY_TYPES) { "Invalid entity type in backup" }
            require(row.canonicalKey.isNotBlank() && row.canonicalKey.length <= 400) {
                "Invalid canonical key in backup"
            }
            require(row.description == null || row.description.length <= 10000) {
                "Invalid entity description in backup"
            }
            require(row.createdAt > 0L) { "Invalid entity creation time in backup" }
        }
        snapshot.mentions.forEach { row ->
            canonicalUuid(row.evidenceId)
            canonicalUuid(row.entityId)
            require(row.evidenceId in evidenceSet) { "Backup mention references missing evidence" }
            require(row.entityId in entitySet) { "Backup mention references missing entity" }
            require(row.context == null || row.context.length <= 10000) { "Invalid mention context in backup" }
        }
        require(snapshot.mentions.map { it.evidenceId to it.entityId }.distinct().size == snapshot.mentions.size) {
            "Duplicate evidence/entity mention pair in backup"
        }
    }

    private fun canonicalUuid(value: String): String {
        val canonical = runCatching { UUID.fromString(value).toString() }.getOrNull()
        require(canonical != null && canonical.equals(value, ignoreCase = true)) { "Invalid UUID in backup" }
        return canonical
    }

    private fun isUtcTimestamp(value: String): Boolean =
        value.endsWith("Z") && runCatching { Instant.parse(value) }.isSuccess

    private fun readBounded(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= MAX_BACKUP_BYTES) { "Backup file exceeds maximum supported size" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun canonicalJson(value: Any?): String = when (value) {
        is JSONObject -> {
            val keys = value.keys().asSequence().toList().sorted()
            keys.joinToString(prefix = "{", postfix = "}", separator = ",") { key ->
                JSONObject.quote(key) + ":" + canonicalJson(value.get(key))
            }
        }
        is JSONArray -> (0 until value.length()).joinToString(prefix = "[", postfix = "]", separator = ",") {
            canonicalJson(value.get(it))
        }
        is String -> JSONObject.quote(value)
        JSONObject.NULL -> "null"
        is Number, is Boolean -> value.toString()
        else -> error("Unsupported JSON value in backup")
    }

    private fun JSONObject.putNullable(name: String, value: String?): JSONObject =
        put(name, value ?: JSONObject.NULL)

    private fun JSONObject.nullableString(name: String): String? {
        require(has(name)) { "Backup is missing field: $name" }
        val value = get(name)
        if (value === JSONObject.NULL) return null
        return value as? String ?: throw IllegalArgumentException("Invalid backup field: $name")
    }

    companion object {
        private const val FORMAT_NAME = "atlas-osint-local-backup"
        private const val FORMAT_VERSION = 1
        private const val MAX_BACKUP_BYTES = 50 * 1024 * 1024
        private const val MAX_RECORDS = 100_000
        private val CONTENT_HASH_PATTERN = Regex("^[a-f0-9]{64}$")
        private val SOURCE_TYPES = setOf(
            "web", "news", "government", "company", "academic",
            "international_organization", "legal", "other"
        )
        private val ENTITY_TYPES = setOf("person", "company", "organization", "place", "event", "other")
    }
}
