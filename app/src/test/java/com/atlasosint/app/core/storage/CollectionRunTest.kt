package com.atlasosint.app.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class CollectionRunTest {
    @Test
    fun runningRunHasNoFinishTime() {
        val run = CollectionRun(
            id = "run-1",
            sourceId = "source-1",
            connectorId = "connector-1",
            status = CollectionRunStatus.RUNNING,
            startedAt = Instant.parse("2026-12-23T10:00:00Z")
        )
        assertEquals(CollectionRunStatus.RUNNING, run.status)
    }

    @Test
    fun finishedRunRequiresFinishTime() {
        assertThrows(IllegalArgumentException::class.java) {
            CollectionRun(
                id = "run-2",
                sourceId = "source-1",
                connectorId = "connector-1",
                status = CollectionRunStatus.SUCCEEDED,
                startedAt = Instant.parse("2026-12-23T10:00:00Z")
            )
        }
    }

    @Test
    fun savedCountCannotExceedSeenCount() {
        assertThrows(IllegalArgumentException::class.java) {
            CollectionRun(
                id = "run-3",
                sourceId = "source-1",
                connectorId = "connector-1",
                status = CollectionRunStatus.RUNNING,
                startedAt = Instant.parse("2026-12-23T10:00:00Z"),
                itemsSeen = 2,
                itemsSaved = 3
            )
        }
    }
}
