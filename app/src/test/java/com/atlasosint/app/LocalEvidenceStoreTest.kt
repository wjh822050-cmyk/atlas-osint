package com.atlasosint.app

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalEvidenceStoreTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var store: LocalEvidenceStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        databaseName = "atlas-test-" + UUID.randomUUID() + ".db"
        store = LocalEvidenceStore(context, databaseName)
    }

    @After
    fun tearDown() {
        store.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun applicationReusesEvidenceStoreForTheWholeProcess() {
        val app = context.applicationContext as AtlasApplication
        assertTrue(app.evidenceStore === app.evidenceStore)
    }

    @Test
    fun savesCanonicalEvidenceAndPersistsAcrossStoreReopen() {
        val id = store.save("  Report title  ", "  https://example.com/report  ")
        store.close()

        store = LocalEvidenceStore(context, databaseName)
        val saved = store.getLatest().single()

        assertEquals(id, saved.id)
        assertTrue(UUID.fromString(saved.id).version() == 4)
        assertEquals("Report title", saved.title)
        assertEquals("https://example.com/report", saved.url)
        assertEquals("web", saved.sourceType)
        assertNull(saved.sourceName)
        assertNull(saved.publishedAt)
        assertNull(saved.collectedAt)
        assertNotNull(saved.createdAt)
        assertTrue(saved.createdAt > 0L)
    }

    @Test
    fun storesOptionalProvenanceFieldsWithCanonicalValidation() {
        val hash = "A".repeat(64)
        val id = store.save(
            title = "Public record",
            url = "https://example.org/source",
            sourceName = "  Example Publisher ",
            sourceType = "news",
            publishedAt = "2026-12-06T12:30:00Z",
            collectedAt = "2026-12-06T12:40:00Z",
            excerpt = "  Relevant excerpt  ",
            contentHash = hash
        )

        val saved = store.getLatest().single()
        assertEquals(id, saved.id)
        assertEquals("Example Publisher", saved.sourceName)
        assertEquals("news", saved.sourceType)
        assertEquals("2026-12-06T12:30:00Z", saved.publishedAt)
        assertEquals("2026-12-06T12:40:00Z", saved.collectedAt)
        assertEquals("Relevant excerpt", saved.excerpt)
        assertEquals("a".repeat(64), saved.contentHash)
    }

    @Test
    fun savesEntitiesAndLinksMentionsWithCascadeDelete() {
        val evidenceId = store.save("Public report", "https://example.org/report")
        val entityId = store.saveEntity(
            name = "  Example Organization ",
            entityType = " ORGANIZATION ",
            canonicalKey = "org:example",
            description = "  Publicly documented organization "
        )
        val mentionId = store.linkEntityMention(
            evidenceId = evidenceId,
            entityId = entityId,
            context = "  Named in the report "
        )

        assertTrue(UUID.fromString(entityId).version() == 4)
        assertTrue(UUID.fromString(mentionId).version() == 4)
        assertEquals("Example Organization", store.getEntities().single().name)
        assertEquals("organization", store.getEntities().single().entityType)
        assertEquals("org:example", store.getEntities().single().canonicalKey)
        assertEquals("Publicly documented organization", store.getEntities().single().description)

        val mention = store.getMentionsForEvidence(evidenceId).single()
        assertEquals(mentionId, mention.id)
        assertEquals(evidenceId, mention.evidenceId)
        assertEquals(entityId, mention.entityId)
        assertEquals("Named in the report", mention.context)

        assertTrue(store.deleteEvidence(evidenceId))
        assertTrue(store.getMentionsForEvidence(evidenceId).isEmpty())
        assertFalse(store.deleteEvidence(evidenceId))
        assertEquals(1, store.getEntities().size)
    }

    @Test
    fun rejectsInvalidEntityAndMentionData() {
        val blankName = runCatching {
            store.saveEntity("  ", "organization", "org:blank")
        }.exceptionOrNull()
        val unknownType = runCatching {
            store.saveEntity("Example", "unknown", "example:unknown")
        }.exceptionOrNull()
        val invalidMentionId = runCatching {
            store.getMentionsForEvidence("not-a-uuid")
        }.exceptionOrNull()

        assertTrue(blankName is IllegalArgumentException)
        assertTrue(unknownType is IllegalArgumentException)
        assertTrue(invalidMentionId is IllegalArgumentException)
        assertTrue(store.getEntities().isEmpty())
    }

    @Test
    fun migratesPopulatedVersionOneDatabaseWithoutLosingExistingEvidence() {
        store.close()
        context.deleteDatabase(databaseName)

        val legacySavedAt = 1_786_000_000_123L
        val legacyDb = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        legacyDb.execSQL(
            """CREATE TABLE evidence (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            )""".trimIndent()
        )
        legacyDb.execSQL(
            "INSERT INTO evidence (title, url, saved_at) VALUES (?, ?, ?)",
            arrayOf<Any>("Legacy report", "https://example.com/legacy", legacySavedAt)
        )
        legacyDb.version = 1
        legacyDb.close()

        store = LocalEvidenceStore(context, databaseName)
        val migrated = store.getLatest().single()

        assertEquals("Legacy report", migrated.title)
        assertEquals("https://example.com/legacy", migrated.url)
        assertEquals(legacySavedAt, migrated.createdAt)
        assertEquals("web", migrated.sourceType)
        assertNull(migrated.sourceName)
        assertNull(migrated.publishedAt)
        assertNull(migrated.collectedAt)
        assertNull(migrated.excerpt)
        assertNull(migrated.contentHash)
        assertTrue(UUID.fromString(migrated.id).version() == 4)

        val stableId = migrated.id
        val entityId = store.saveEntity("Legacy entity", "organization", "org:legacy")
        val mentionId = store.linkEntityMention(stableId, entityId, "Legacy relationship")
        assertTrue(UUID.fromString(mentionId).version() == 4)
        assertEquals(1, store.getMentionsForEvidence(stableId).size)

        store.close()
        store = LocalEvidenceStore(context, databaseName)
        assertEquals(stableId, store.getLatest().single().id)
        assertEquals(entityId, store.getEntities().single().id)
        assertEquals(1, store.getMentionsForEvidence(stableId).size)
    }

    @Test
    fun returnsOnlyRequestedNumberOfLatestRows() {
        val firstId = store.save("First", "https://example.com/1")
        val secondId = store.save("Second", "https://example.com/2")
        store.save("Third", "https://example.com/3")

        val latest = store.getLatest(limit = 2)

        assertEquals(2, latest.size)
        assertFalse(latest.any { it.id == firstId })
        assertTrue(latest.any { it.id == secondId })
    }


    @Test
    fun updatesSearchesAndDeletesEvidenceWithoutChangingItsCanonicalId() {
        val newsId = store.save(
            title = "Market outlook report",
            url = "https://example.org/market",
            sourceName = "Example News",
            sourceType = "news"
        )
        val filingId = store.save(
            title = "Company annual filing",
            url = "https://example.org/filing",
            sourceType = "company"
        )
        val original = store.getLatest().first { it.id == newsId }

        assertEquals(listOf(newsId), store.searchEvidence("market", "news").map { it.id })
        assertEquals(listOf(filingId), store.searchEvidence("annual", "company").map { it.id })

        assertTrue(
            store.updateEvidence(
                id = newsId,
                title = "Updated market report",
                url = "https://example.org/market-updated",
                sourceName = "Example Publisher",
                sourceType = "government"
            )
        )
        val updated = store.getLatest().first { it.id == newsId }
        assertEquals(newsId, updated.id)
        assertEquals("Updated market report", updated.title)
        assertEquals("government", updated.sourceType)
        assertEquals(original.createdAt, updated.createdAt)
        assertEquals(listOf(newsId), store.searchEvidence("updated", "government").map { it.id })

        assertTrue(store.deleteEvidence(filingId))
        assertTrue(store.searchEvidence("annual").isEmpty())
    }


    @Test
    fun filtersEvidenceBySourceTypeAndSearchesWithinFilteredRecords() {
        val newsId = store.save("Global news update", "https://example.org/news", sourceType = "news")
        store.save("Government filing", "https://example.org/gov", sourceType = "government")

        assertEquals(
            listOf(newsId),
            store.searchEvidence("global", sourceType = "news").map { it.id }
        )
        assertTrue(store.searchEvidence("global", sourceType = "government").isEmpty())
    }

    @Test
    fun updateReturnsFalseForUnknownEvidenceAndLeavesExistingRecordUnchanged() {
        val existingId = store.save(
            title = "Original record",
            url = "https://example.org/original",
            sourceName = "Original source",
            sourceType = "news"
        )
        val before = store.getLatest().single()

        assertFalse(
            store.updateEvidence(
                id = UUID.randomUUID().toString(),
                title = "Should not be saved",
                url = "https://example.org/missing"
            )
        )
        assertEquals(before, store.getLatest().single())
        assertEquals(existingId, store.getLatest().single().id)
    }

    @Test
    fun searchesEvidenceAcrossUrlSourceNameAndExcerptAndEscapesLikeWildcards() {
        val urlId = store.save(
            title = "Unrelated title",
            url = "https://example.org/special-report",
            sourceType = "web"
        )
        val sourceId = store.save(
            title = "Another record",
            url = "https://example.org/source",
            sourceName = "Example Research Desk",
            sourceType = "news"
        )
        val excerptId = store.save(
            title = "Third record",
            url = "https://example.org/excerpt",
            excerpt = "Evidence contains alpha_beta and 50% coverage",
            sourceType = "academic"
        )

        assertEquals(listOf(urlId), store.searchEvidence("special-report").map { it.id })
        assertEquals(listOf(sourceId), store.searchEvidence("Research Desk").map { it.id })
        assertEquals(listOf(excerptId), store.searchEvidence("alpha_beta").map { it.id })
        assertEquals(listOf(excerptId), store.searchEvidence("50%").map { it.id })
        assertTrue(store.searchEvidence("alphaXbeta").isEmpty())
        assertTrue(store.searchEvidence("50x").isEmpty())
    }

    @Test
    fun rejectsInvalidEvidenceBeforeWritingToDatabase() {
        val invalidInputs = listOf(
            "" to "https://example.com",
            "   " to "https://example.com",
            "Title" to "javascript:alert(1)",
            "Title" to "https://",
            "x".repeat(501) to "https://example.com",
            "Title" to "https://example.com/" + "x".repeat(2048)
        )

        invalidInputs.forEach { (title, url) ->
            try {
                store.save(title, url)
                throw AssertionError("Expected invalid evidence to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected validation failure.
            }
        }
        assertTrue(store.getLatest().isEmpty())
    }

    @Test
    fun rejectsInvalidCanonicalMetadata() {
        val invalidSourceType = runCatching {
            store.save("Title", "https://example.com", sourceType = "unknown")
        }.exceptionOrNull()
        val invalidTimestamp = runCatching {
            store.save("Title", "https://example.com", publishedAt = "2026-12-06T12:00:00+01:00")
        }.exceptionOrNull()
        val invalidHash = runCatching {
            store.save("Title", "https://example.com", contentHash = "not-a-hash")
        }.exceptionOrNull()

        assertTrue(invalidSourceType is IllegalArgumentException)
        assertTrue(invalidTimestamp is IllegalArgumentException)
        assertTrue(invalidHash is IllegalArgumentException)
        assertTrue(store.getLatest().isEmpty())
    }

    @Test
    fun closeIsSafeToCallRepeatedlyAndStoreCanReopenDatabase() {
        store.save("Before close", "https://example.com/before")
        store.close()
        store.close()

        assertEquals("Before close", store.getLatest().single().title)
    }

    @Test
    fun rejectsOutOfRangeQueryLimits() {
        listOf(0, -1, 1001).forEach { limit ->
            try {
                store.getLatest(limit)
                throw AssertionError("Expected invalid limit to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected validation failure.
            }
        }
    }

    @Test
    fun saveIfAbsentDoesNotDuplicateProviderArticles() {
        val first = store.saveIfAbsent(
            title = "GDELT article",
            url = "https://news.example.org/story",
            sourceName = "GDELT Project",
            sourceType = "news",
            publishedAt = "2026-12-07T09:00:00Z",
            collectedAt = "2026-12-07T09:01:00Z",
            excerpt = "language=English",
            contentHash = "a".repeat(64)
        )
        val duplicate = store.saveIfAbsent(
            title = "GDELT article updated",
            url = "https://news.example.org/story",
            sourceName = "GDELT Project",
            sourceType = "news",
            publishedAt = null,
            collectedAt = "2026-12-07T09:02:00Z",
            excerpt = null,
            contentHash = null
        )

        assertTrue(first.second)
        assertEquals(first.first, duplicate.first)
        assertFalse(duplicate.second)
        assertEquals(1, store.getLatest().size)
    }


}
