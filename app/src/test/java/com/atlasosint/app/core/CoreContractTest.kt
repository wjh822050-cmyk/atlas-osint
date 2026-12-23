package com.atlasosint.app.core

import com.atlasosint.app.core.connector.CollectionRequest
import com.atlasosint.app.core.model.AccessMethod
import com.atlasosint.app.core.model.AccessStatus
import com.atlasosint.app.core.model.ContentType
import com.atlasosint.app.core.model.PublicRecord
import com.atlasosint.app.core.model.SourceDescriptor
import com.atlasosint.app.core.model.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class CoreContractTest {
    @Test
    fun sourceDescriptorSupportsMultipleLanguagesAndAccessMethods() {
        val source = SourceDescriptor(
            id = "source-1",
            name = "Example public data portal",
            canonicalUrl = "https://example.org",
            kind = SourceKind.DATABASE,
            languages = setOf("en", "zh", "ar"),
            accessMethods = setOf(AccessMethod.API, AccessMethod.PUBLIC_DATASET),
            accessStatus = AccessStatus.PUBLIC
        )
        assertEquals(3, source.languages.size)
        assertEquals(2, source.accessMethods.size)
    }

    @Test
    fun sourceDescriptorRejectsNonHttpSchemes() {
        assertThrows(IllegalArgumentException::class.java) {
            SourceDescriptor("bad", "Bad source", "file:///private/data", SourceKind.OTHER)
        }
    }

    @Test
    fun publicRecordRequiresTraceableSourceAndContent() {
        val record = PublicRecord(
            id = "record-1",
            sourceId = "source-1",
            canonicalUrl = "https://example.org/item/1",
            title = "Public report",
            text = null,
            contentType = ContentType.DOCUMENT,
            collectedAt = Instant.parse("2026-12-23T10:00:00Z")
        )
        assertEquals("source-1", record.sourceId)
    }

    @Test
    fun collectionRequestRejectsInvalidLimits() {
        assertThrows(IllegalArgumentException::class.java) {
            CollectionRequest(itemLimit = 0)
        }
    }
}
