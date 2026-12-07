package com.atlasosint.app

import android.content.Context
import com.atlasosint.app.data.backup.LocalBackupService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalBackupServiceTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var store: LocalEvidenceStore
    private lateinit var backup: LocalBackupService

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        databaseName = "atlas-backup-" + UUID.randomUUID() + ".db"
        store = LocalEvidenceStore(context, databaseName)
        backup = LocalBackupService(store)
    }

    @After
    fun tearDown() {
        store.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun exportsAndRestoresEvidenceEntitiesAndRelationships() {
        val evidenceId = store.save("Source report", "https://example.org/report")
        val entityId = store.saveEntity("Example Org", "organization", "org:example")
        store.linkEntityMention(evidenceId, entityId, "Named in the report")

        val output = ByteArrayOutputStream()
        backup.exportTo(output)
        store.save("Temporary record", "https://example.org/temp")
        backup.restoreFrom(ByteArrayInputStream(output.toByteArray()))

        assertEquals(listOf(evidenceId), store.getLatest(10).map { it.id })
        assertEquals(listOf(entityId), store.getEntities().map { it.id })
        val mention = store.getMentionsForEvidence(evidenceId).single()
        assertEquals(entityId, mention.entityId)
        assertEquals("Named in the report", mention.context)
    }

    @Test
    fun rejectsCorruptBackupWithoutChangingCurrentRecords() {
        store.save("Keep this record", "https://example.org/keep")
        val output = ByteArrayOutputStream()
        backup.exportTo(output)
        val corrupt = output.toByteArray().toString(Charsets.UTF_8)
            .replace("Keep this record", "Altered record")
            .toByteArray(Charsets.UTF_8)

        assertThrows(IllegalArgumentException::class.java) {
            backup.restoreFrom(ByteArrayInputStream(corrupt))
        }
        assertEquals("Keep this record", store.getLatest().single().title)
    }

    @Test
    fun backupSnapshotAndDatabaseWritesShareTheStoreMonitor() {
        val started = CountDownLatch(2)
        val completed = CountDownLatch(2)
        val exportThread = Thread {
            started.countDown()
            try {
                backup.exportTo(ByteArrayOutputStream())
            } finally {
                completed.countDown()
            }
        }
        val writeThread = Thread {
            started.countDown()
            try {
                store.save("Concurrent record", "https://example.org/concurrent")
            } finally {
                completed.countDown()
            }
        }

        synchronized(store) {
            exportThread.start()
            writeThread.start()
            assertTrue("Both operations should start", started.await(2, TimeUnit.SECONDS))
            assertTrue(
                "Backup and database writes must wait for the store monitor",
                !completed.await(200, TimeUnit.MILLISECONDS)
            )
        }

        assertTrue("Both operations should finish after the monitor is released", completed.await(2, TimeUnit.SECONDS))
        exportThread.join(2_000)
        writeThread.join(2_000)
        assertTrue("Backup export should finish", !exportThread.isAlive)
        assertTrue("Database write should finish", !writeThread.isAlive)
        assertEquals(1, store.getLatest().size)
    }
}
