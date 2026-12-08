package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSearchRelevanceTest {
    private fun result(id: String, title: String, excerpt: String? = null) = UnifiedSearchResult(
        id = id,
        title = title,
        url = "https://example.org/$id",
        sourceName = "Test source",
        sourceType = UnifiedSearchSourceType.NEWS,
        region = null,
        publishedAt = null,
        sourceUpdatedAt = null,
        collectedAt = "2026-12-08T00:00:00Z",
        excerpt = excerpt,
        contentHash = id,
        publisher = null
    )

    @Test
    fun requiresEveryQueryTermAcrossTitleAndExcerpt() {
        assertNotNull(searchRelevanceScore("climate policy", "Climate report", "Policy changes announced"))
        assertNull(searchRelevanceScore("climate policy", "Climate report", "New temperature findings"))
    }

    @Test
    fun exactTitlePhraseRanksAboveTermsSplitAcrossFields() {
        val ranked = rankUnifiedSearchResults(
            listOf(
                result("split", "Policy update", "Research on climate systems"),
                result("exact", "Climate policy update", "New measures announced"),
                result("partial", "Climate report", "Temperature research")
            ),
            "climate policy"
        )

        assertEquals(listOf("exact", "split"), ranked.map { it.id })
    }

    @Test
    fun matchesCjkTermsAndDoesNotMatchLatinSubstrings() {
        assertTrue(searchRelevanceScore("台湾 海峡", "台湾海峡局势更新", null) != null)
        assertNull(searchRelevanceScore("art", "Earth science update", null))
    }
}
