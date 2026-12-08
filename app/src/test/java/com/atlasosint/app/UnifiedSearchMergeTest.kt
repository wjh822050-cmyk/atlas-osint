package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UnifiedSearchMergeTest {
    private fun result(
        id: String,
        url: String,
        title: String,
        publishedAt: String? = null,
        sourceUpdatedAt: String? = null
    ) = UnifiedSearchResult(
        id = id,
        title = title,
        url = url,
        sourceName = "Test source",
        sourceType = UnifiedSearchSourceType.NEWS,
        region = null,
        publishedAt = publishedAt,
        sourceUpdatedAt = sourceUpdatedAt,
        collectedAt = "2026-12-07T10:00:00Z",
        excerpt = null,
        contentHash = id,
        publisher = null
    )

    @Test
    fun removesDuplicateUrlsAcrossSourcesIgnoringCaseAndWhitespace() {
        val merged = mergeUnifiedSearchResults(
            listOf(
                result("a", "https://example.org/story", "First"),
                result("b", " https://EXAMPLE.org/story ", "Duplicate"),
                result("c", "https://example.org/other", "Other")
            )
        )
        assertEquals(2, merged.size)
        assertEquals(setOf("https://example.org/story", "https://example.org/other"), merged.map { it.url }.toSet())
    }

    @Test
    fun rejectsBlankTitlesInvalidUrlsAndMissingSourceMetadataBeforeMerge() {
        val merged = mergeUnifiedSearchResults(
            listOf(
                result("blank-title", "https://example.org/blank", "   "),
                result("bad-scheme", "javascript:alert(1)", "Unsafe"),
                result("no-host", "https:///missing-host", "No host"),
                result("no-source", "https://example.org/no-source", "Missing source").copy(sourceName = " "),
                result("placeholder", "https://example.org/placeholder", "No results found"),
                result("valid", "https://example.org/valid", "Valid result")
            )
        )
        assertEquals(listOf("valid"), merged.map { it.id })
    }

    @Test
    fun ordersResultsByAvailableSourceTimestampNewestFirst() {
        val merged = mergeUnifiedSearchResults(
            listOf(
                result("old", "https://example.org/old", "Old", publishedAt = "2026-01-01T00:00:00Z"),
                result("new", "https://example.org/new", "New", sourceUpdatedAt = "2026-12-01T00:00:00Z")
            )
        )
        assertEquals(listOf("new", "old"), merged.map { it.id })
    }
}
