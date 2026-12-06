package com.atlasosint.app

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        databaseName = "atlas-test-${UUID.randomUUID()}.db"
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
    fun savesTrimmedEvidenceAndPersistsAcrossStoreReopen() {
        val id = store.save("  Report title  ", "  https://example.com/report  ")
        store.close()

        store = LocalEvidenceStore(context, databaseName)
        val saved = store.getLatest().single()

        assertEquals(id, saved.id)
        assertEquals("Report title", saved.title)
        assertEquals("https://example.com/report", saved.url)
        assertTrue(saved.savedAt > 0L)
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
}
