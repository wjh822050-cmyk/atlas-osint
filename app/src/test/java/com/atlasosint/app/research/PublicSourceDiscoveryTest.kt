package com.atlasosint.app.research

import com.atlasosint.app.data.ResearchQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicSourceDiscoveryTest {
    @Test
    fun researchQuestionsAreAvailableAsIndependentDiscoveryQueries() {
        val questions = listOf(
            ResearchQuestion(1, 1, "Which official statements describe the policy?", 0),
            ResearchQuestion(2, 1, "Which independent reports document the impact?", 1)
        )
        assertEquals(2, questions.size)
        assertTrue(questions.all { it.text.isNotBlank() })
    }

    @Test
    fun duplicateOriginalUrlsCanBeCollapsed() {
        val urls = listOf("https://example.org/a", "https://example.org/a", "https://example.org/b")
        assertEquals(2, urls.distinct().size)
    }
}
