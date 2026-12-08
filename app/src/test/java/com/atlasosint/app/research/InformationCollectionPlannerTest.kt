package com.atlasosint.app.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InformationCollectionPlannerTest {
    private fun sampleTask(
        topic: String = "外交政策",
        questions: List<String> = listOf(
            "事件／活动经过｜在指定时间和地区发生了哪些关键事件？",
            "时间线与地点｜各关键节点分别发生于何时、何地？",
            "参与者与角色｜涉及哪些国家、组织或机构？",
            "公开立场｜各方发布过哪些正式声明？",
            "独立证据｜有哪些原始文件和独立材料支持关键说法？",
            "影响评估｜事件产生了哪些可观察影响？",
            "分歧与反证｜不同来源有哪些矛盾和反向证据？"
        )
    ) = ResearchTask(
        id = "test-task",
        taskNumber = "ATLAS-TEST",
        title = "测试研究任务",
        originalQuestion = "研究某项国际事件",
        researchObject = "相关国家和组织",
        topics = topic,
        timeRange = "最近30天",
        geographicScope = "相关地区",
        coreQuestions = listOf("不应取代第二步已保存的细化问题"),
        researchFocus = "保留未知信息",
        status = ResearchTaskStatus.NOT_STARTED,
        createdAt = 1L,
        updatedAt = 1L,
        investigationQuestions = questions
    )

    @Test
    fun createsSeparateWorkstreamsForDifferentInvestigationDimensions() {
        val plan = InformationCollectionPlanner.plan(sampleTask())
        val titles = plan.workstreams.map { it.title }

        assertTrue(titles.contains("事件经过与时间线"))
        assertTrue(titles.contains("参与者与关系"))
        assertTrue(titles.contains("各方公开立场"))
        assertTrue(titles.contains("独立核验"))
        assertTrue(titles.contains("影响与结果"))
        assertTrue(titles.contains("分歧与反证"))
    }

    @Test
    fun selectsOfficialSourcesForOfficialPositionsAndMediaAsSupportingContext() {
        val plan = InformationCollectionPlanner.plan(sampleTask())
        val positions = plan.workstreams.first { it.title == "各方公开立场" }

        assertTrue(positions.instructions.contains("优先渠道：各国政府公开资料"))
        assertTrue(positions.instructions.contains("国际组织公开资料"))
        assertTrue(positions.instructions.contains("辅助渠道：新闻媒体及通讯社"))
        assertFalse(positions.instructions.contains("企业及行业公开资料"))
        assertFalse(positions.instructions.contains("法律、司法和监管资料"))
    }

    @Test
    fun selectsStatisticsAndIndustryEvidenceForImpactQuestions() {
        val plan = InformationCollectionPlanner.plan(sampleTask(topic = "经济与贸易"))
        val impact = plan.workstreams.first { it.title == "影响与结果" }

        assertTrue(impact.instructions.contains("官方统计与公共数据"))
        assertTrue(impact.instructions.contains("国际组织公开资料"))
        assertTrue(impact.instructions.contains("国家统计机构、中央银行"))
        assertTrue(impact.instructions.contains("统计口径"))
    }

    @Test
    fun usesSavedSecondStageQuestionsRatherThanReplacingThemWithOriginalQuestion() {
        val plan = InformationCollectionPlanner.plan(sampleTask())
        val linked = plan.workstreams.flatMap { it.relatedQuestions }

        assertTrue(linked.contains("公开立场｜各方发布过哪些正式声明？"))
        assertFalse(linked.any { it.contains("不应取代第二步") })
    }

    @Test
    fun includesRulesForProvenanceSourceIndependenceAndUnknownInformation() {
        val plan = InformationCollectionPlanner.plan(sampleTask())

        assertTrue(plan.generalRules.any { it.contains("原始网址") })
        assertTrue(plan.generalRules.any { it.contains("共同上游来源") })
        assertTrue(plan.generalRules.any { it.contains("分析推断") })
        assertTrue(plan.excludedSources.any { it.contains("合法可访问的公开资料") })
    }

    @Test
    fun fallsBackToCoreQuestionsWhenSecondStageQuestionsAreUnavailable() {
        val plan = InformationCollectionPlanner.plan(
            sampleTask(questions = emptyList()).copy(
                coreQuestions = listOf("官方立场｜相关政府发布了哪些正式声明？")
            )
        )

        assertEquals(1, plan.workstreams.size)
        assertTrue(plan.workstreams.single().relatedQuestions.single().contains("官方立场"))
        assertEquals("各方公开立场", plan.workstreams.single().title)
    }
}
