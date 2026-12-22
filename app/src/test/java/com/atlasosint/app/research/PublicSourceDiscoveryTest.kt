package com.atlasosint.app.research

import com.atlasosint.app.data.ResearchQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicSourceDiscoveryTest {
    @Test
    fun broadCurrentChinaNewsGoalProducesShortTopicalQueries() {
        val queries = PublicSourceDiscovery.discoveryQueries("中国截至今天的新闻", emptyList())
        assertTrue(queries.size >= 3)
        assertTrue(queries.any { it.contains("中国 新闻") })
        assertTrue(queries.any { it.contains("国内 国际") })
        assertTrue(queries.none { it.contains("围绕") || it.length > 40 })
    }

    @Test
    fun specificResearchGoalsIncludeObjectiveAndResearchQuestions() {
        val questions = listOf(
            ResearchQuestion(1, 1, "Which official statements describe the policy?", 0),
            ResearchQuestion(2, 1, "Which independent reports document the impact?", 1)
        )
        val queries = PublicSourceDiscovery.discoveryQueries("调查某项具体政策", questions)
        assertTrue(queries.contains("调查某项具体政策"))
        assertTrue(queries.contains(questions[0].text))
        assertTrue(queries.contains(questions[1].text))
    }

    @Test
    fun eachQueryUsesMultipleGoogleNewsLanguageAndRegionEditions() {
        val feeds = PublicSourceDiscovery.feedUrls("中国 新闻 when:1d")
        assertEquals(4, feeds.size)
        assertTrue(feeds.any { it.first.contains("简体中文") && it.second.contains("hl=zh-CN") })
        assertTrue(feeds.any { it.first.contains("繁体中文") && it.second.contains("hl=zh-TW") })
        assertTrue(feeds.any { it.first.contains("美国英语") && it.second.contains("hl=en-US") })
        assertTrue(feeds.any { it.first.contains("英国英语") && it.second.contains("hl=en-GB") })
    }

    @Test
    fun queryIsUrlEncodedForSearchRequests() {
        val feeds = PublicSourceDiscovery.feedUrls("中国 新闻 when:1d")
        assertTrue(feeds.all { it.second.contains("%") })
    }
}
