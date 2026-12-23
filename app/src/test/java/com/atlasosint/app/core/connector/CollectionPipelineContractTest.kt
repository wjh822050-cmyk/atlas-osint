package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.ContentType
import com.atlasosint.app.core.model.PublicRecord
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CollectionPipelineContractTest {
    @Test fun connectorBatchCanCarrySourceNativePayload() {
        val record = PublicRecord("r1", "s1", "https://example.org/a", "A report", "Normalized text",
            contentType = ContentType.ARTICLE, collectedAt = Instant.parse("2026-12-23T10:00:00Z"),
            rawPayload = "<item><title>A report</title></item>")
        assertEquals("<item><title>A report</title></item>", record.rawPayload)
    }
}
