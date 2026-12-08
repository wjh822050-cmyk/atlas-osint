package com.atlasosint.app.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ResearchTaskParserTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun extractsCountryTopicsAndMarksVagueRecentRange() {
        val draft = ResearchTaskParser.parse("俄罗斯近期发生了什么军事和外交变化？", today)
        assertTrue(draft.researchObject.contains("俄罗斯"))
        assertTrue(draft.topics.contains("军事"))
        assertTrue(draft.topics.contains("外交"))
        assertTrue(draft.geographicScope.contains("俄罗斯"))
        assertTrue(draft.timeRange.contains("待确认"))
        assertTrue(draft.coreQuestions.isNotEmpty())
    }

    @Test
    fun calculatesExplicitSevenDayWindow() {
        val draft = ResearchTaskParser.parse("研究俄罗斯过去7天的军事活动", today)
        assertEquals("最近7天（2026-12-02 至 2026-12-08）", draft.timeRange)
    }

    @Test
    fun doesNotInventUnknownResearchObject() {
        val draft = ResearchTaskParser.parse("某个组织正在进行什么活动？", today)
        assertTrue(draft.researchObject.contains("待明确"))
        assertEquals("待确认研究主题", draft.topics)
        assertTrue(draft.coreQuestions.any { it.contains("活动") })
    }

    @Test
    fun recognizesRegionAndOrganization() {
        val draft = ResearchTaskParser.parse("分析北约在欧洲近期的军事活动", today)
        assertTrue(draft.researchObject.contains("北约"))
        assertTrue(draft.geographicScope.contains("欧洲"))
        assertTrue(draft.topics.contains("军事"))
    }

    @Test
    fun recognizesAsciiAcronymBesideChineseText() {
        val draft = ResearchTaskParser.parse("NATO近期在欧洲开展军事行动", today)
        assertTrue(draft.researchObject.contains("北大西洋公约组织"))
        assertTrue(draft.geographicScope.contains("欧洲"))
        assertTrue(draft.topics.contains("军事"))
    }
    @Test
    fun detectsCountryAndOrganizationTogetherAndBuildsAnUnverifiedFramework() {
        val draft = ResearchTaskParser.parse("俄罗斯和北约近期军事活动有哪些变化？", today)

        assertTrue(draft.researchObject.contains("俄罗斯"))
        assertTrue(draft.researchObject.contains("北大西洋公约组织"))
        assertTrue(draft.researchOverview.contains("没有联网检索"))
        assertTrue(draft.potentialActors.contains("不代表已确认"))
        assertTrue(draft.researchFocus.contains("多来源交叉核对"))
        assertTrue(draft.coreQuestions.isNotEmpty())
    }

    @Test
    fun providesReviewGuidanceEvenWhenTheSubjectIsUnclear() {
        val draft = ResearchTaskParser.parse("某个组织正在进行什么活动？", today)

        assertTrue(draft.researchOverview.isNotBlank())
        assertTrue(draft.potentialActors.contains("没有从问题中识别出明确实体"))
        assertTrue(draft.researchFocus.contains("待确认项"))
    }
}
