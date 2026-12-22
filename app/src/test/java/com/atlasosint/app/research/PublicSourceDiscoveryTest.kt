package com.atlasosint.app.research

import com.atlasosint.app.data.CollectedResearchItem
import com.atlasosint.app.data.ResearchQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicSourceDiscoveryTest {
    @Test
    fun broadCurrentChinaNewsGoalProducesShortTopicalQueries() {
        val queries = PublicSourceDiscovery.discoveryQueries("中国截至今天的新闻", emptyList())
        assertTrue(queries.size >= 3)
        assertTrue(queries.any { it.contains("中国") && it.contains("after:") && it.contains("before:") })
        assertTrue(queries.any { it.contains("国内新闻") && it.contains("after:") && it.contains("before:") })
        assertTrue(queries.none { it.contains("围绕") })
        assertTrue(queries.all { it.length <= 60 })
    }

    @Test
    fun specificResearchGoalsUseQuestionDimensionsNotGeneratedParagraphs() {
        val questions = listOf(
            ResearchQuestion(1, 1, "决策主体与过程：围绕“调查某项具体政策”，哪些机构参与？", 0),
            ResearchQuestion(2, 1, "政策目标与动因：围绕“调查某项具体政策”，政策目标是什么？", 1)
        )
        val queries = PublicSourceDiscovery.discoveryQueries("调查某项具体政策", questions)
        assertTrue(queries.contains("调查某项具体政策"))
        assertTrue(queries.any { it.contains("调查某项具体政策") && it.contains("机构 决策 官员") })
        assertTrue(queries.any { it.contains("调查某项具体政策") && it.contains("政策目标 动因 原因") })
        assertTrue(queries.none { it.contains("围绕") || it.contains("哪些机构参与") })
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

    @Test
    fun specificTopicRejectsSameCountryButUnrelatedStory() {
        val irrelevant = item(
            title = "俄罗斯足球队公布新赛季名单",
            summary = "俄罗斯国内体育赛事相关报道",
            publishedAt = "Mon, 21 Dec 2026 12:00:00 GMT"
        )
        val relevant = item(
            title = "俄罗斯对乌克兰发动新一轮军事袭击",
            summary = "乌克兰方面报告相关军事行动与基础设施受损情况",
            publishedAt = "Mon, 21 Dec 2026 12:00:00 GMT"
        )
        assertFalse(PublicSourceDiscovery.isRelevantCandidate(irrelevant, "俄罗斯入侵乌克兰"))
        assertTrue(PublicSourceDiscovery.isRelevantCandidate(relevant, "俄罗斯入侵乌克兰"))
    }

    @Test
    fun todayRequestRejectsOldOrUndatedArticles() {
        val now = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .parse("2026-12-22T17:00:00Z")!!.time
        val today = item(
            title = "中国公布新的经济政策",
            summary = "中国经济政策最新进展",
            publishedAt = "2026-12-22T10:00:00Z"
        )
        val old = item(
            title = "中国公布新的经济政策",
            summary = "中国经济政策相关报道",
            publishedAt = "2026-12-20T10:00:00Z"
        )
        val undated = item(
            title = "中国公布新的经济政策",
            summary = "中国经济政策相关报道",
            publishedAt = ""
        )
        assertTrue(PublicSourceDiscovery.isRelevantCandidate(today, "中国截至今天的新闻", now))
        assertFalse(PublicSourceDiscovery.isRelevantCandidate(old, "中国截至今天的新闻", now))
        assertFalse(PublicSourceDiscovery.isRelevantCandidate(undated, "中国截至今天的新闻", now))
    }


    @Test
    fun explicitDateIsAppliedToSearchQuery() {
        val queries = PublicSourceDiscovery.discoveryQueries("调查2026年12月21日的某项政策", emptyList())
        assertTrue(queries.any { it.contains("after:2026-12-21") && it.contains("before:2026-12-22") })
    }


    private fun item(title: String, summary: String, publishedAt: String) =
        CollectedResearchItem(
            id = 0, taskId = 1, researchQuestion = "", title = title,
            url = "https://example.com/article", source = "test",
            publishedAt = publishedAt, summary = summary, collectedAt = 0L
        )
}
