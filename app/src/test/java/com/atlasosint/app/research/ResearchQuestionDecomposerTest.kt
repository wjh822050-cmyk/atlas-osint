package com.atlasosint.app.research

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchQuestionDecomposerTest {
    private fun sampleTask() = ResearchTask(
        id = "test-task",
        taskNumber = "ATLAS-TEST",
        title = "俄罗斯与北约军事活动研究",
        originalQuestion = "俄罗斯和北约近期军事活动有哪些变化？",
        researchObject = "俄罗斯、北大西洋公约组织（北约）",
        topics = "军事",
        timeRange = "最近30天（2026-11-09 至 2026-12-08）",
        geographicScope = "欧洲",
        coreQuestions = listOf("俄罗斯和北约近期有哪些军事活动？"),
        researchFocus = "核对多方公开资料",
        status = ResearchTaskStatus.NOT_STARTED,
        createdAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun decomposesSavedStageOneContextIntoActionableQuestions() {
        val plan = ResearchQuestionDecomposer.decompose(sampleTask())

        assertTrue(plan.investigationQuestions.size >= 10)
        assertTrue(plan.investigationQuestions.any { it.contains("俄罗斯、北大西洋公约组织") })
        assertTrue(plan.investigationQuestions.any { it.contains("时间线") })
        assertTrue(plan.investigationQuestions.any { it.contains("公开立场") })
        assertTrue(plan.investigationQuestions.any { it.contains("独立证据") })
        assertTrue(plan.informationNeeds.any { it.contains("一手材料") })
        assertTrue(plan.informationNeeds.any { it.contains("来源元数据") })
        assertTrue(plan.unresolvedQuestions.any { it.contains("尚待公开来源核实") })
    }

    @Test
    fun keepsUserCoreQuestionsConnectedToTheSecondStage() {
        val plan = ResearchQuestionDecomposer.decompose(sampleTask())
        assertTrue(plan.investigationQuestions.any { it.contains("第一步核心问题的调查化细化") })
    }

    @Test
    fun doesNotClaimThatDecompositionIsVerifiedResearch() {
        val plan = ResearchQuestionDecomposer.decompose(sampleTask())
        assertFalse(plan.unresolvedQuestions.isEmpty())
        assertTrue(plan.unresolvedQuestions.first().contains("不代表这些事实已经成立"))
    }
}