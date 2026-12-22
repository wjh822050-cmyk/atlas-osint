package com.atlasosint.app.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchQuestionDecomposerTest {
    @Test
    fun returnsFocusedMilitaryAnglesAndUniversalVerification() {
        val questions = ResearchQuestionDecomposer.decompose("调查某国近期军事部署变化及其背景")
        assertTrue(questions.any { it.contains("行动与部署变化") })
        assertTrue(questions.any { it.contains("战略目的与约束") })
        assertTrue(questions.any { it.contains("来源与证据核验") })
        assertTrue(questions.size in 1..8)
    }

    @Test
    fun combinesRelevantDomainsWithoutDuplicateQuestions() {
        val questions = ResearchQuestionDecomposer.decompose("调查政府对半导体出口管制政策的影响")
        assertTrue(questions.any { it.contains("决策主体与过程") })
        assertTrue(questions.any { it.contains("技术与产品事实") || it.contains("产业链影响") })
        assertEquals(questions.size, questions.distinct().size)
    }

    @Test
    fun generalObjectivesStillGetVerificationAndTrackingAngles() {
        val questions = ResearchQuestionDecomposer.decompose("调查某个尚未明确领域的公共事件")
        assertTrue(questions.any { it.contains("来源与证据核验") })
        assertTrue(questions.any { it.contains("时间线与最新状态") })
    }

    @Test
    fun blankObjectiveProducesNoQuestions() {
        assertTrue(ResearchQuestionDecomposer.decompose("  ").isEmpty())
    }
}
