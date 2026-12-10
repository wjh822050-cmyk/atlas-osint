package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsArchiveDbHelperTest {
    @Test
    fun chunksLargeKnownArticleLookupsBelowConservativeSqliteVariableLimit() {
        val links = (1..2_500).map { "https://example.com/article/$it" }

        val batches = NewsArchiveDbHelper.chunkArticleLinks(links)

        assertTrue(batches.isNotEmpty())
        assertTrue(batches.all { it.isNotEmpty() && it.size <= 400 })
        assertEquals(links, batches.flatten())
    }

    @Test
    fun removesNoLinksWhenChunkingDuplicateInput() {
        val links = listOf("https://example.com/a", "https://example.com/a", "https://example.com/b")

        val batches = NewsArchiveDbHelper.chunkArticleLinks(links)

        assertEquals(links, batches.flatten())
        assertTrue(batches.all { it.size <= 400 })
    }
}
