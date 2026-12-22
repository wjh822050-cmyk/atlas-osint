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

    @Test
    fun eachQuestionUsesChineseEnglishAndIndependentNewsSearchFeeds() {
        val feeds = PublicSourceDiscovery.feedUrls("德国经济政策")
        assertEquals(3, feeds.size)
        assertTrue(feeds.any { it.first.contains("中文") && it.second.contains("hl=zh-CN") })
        assertTrue(feeds.any { it.first.contains("英文") && it.second.contains("hl=en-US") })
        assertTrue(feeds.any { it.first.contains("Bing") && it.second.contains("format=rss") })
    }

    @Test
    fun queryIsUrlEncodedForSearchRequests() {
        val feeds = PublicSourceDiscovery.feedUrls("德国经济政策")
        assertTrue(feeds.all { it.second.contains("%") })
    }
}
