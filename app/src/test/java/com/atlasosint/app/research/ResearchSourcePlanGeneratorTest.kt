package com.atlasosint.app.research

import com.atlasosint.app.data.ResearchQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchSourcePlanGeneratorTest {
    @Test
    fun militaryObjectiveIncludesSecurityAndOfficialSources() {
        val questions = listOf(
            ResearchQuestion(1, 1, "哪些军事行动和兵力部署发生变化？", 0),
            ResearchQuestion(2, 1, "哪些官方文件能够核实相关行动？", 1)
        )
        val plan = ResearchSourcePlanGenerator.generate("调查某国近期军事部署变化及其背景", questions)
        val categories = plan.map { it.category }
        assertTrue(categories.contains("军事与安全公开资料"))
        assertTrue(categories.contains("政府与官方原始文件"))
        assertTrue(plan.any { it.relatedQuestions.isNotEmpty() })
    }

    @Test
    fun economicObjectiveIncludesQuantitativeSources() {
        val plan = ResearchSourcePlanGenerator.generate(
            "研究某国通胀、贸易和经济影响",
            listOf(ResearchQuestion(1, 1, "相关经济指标的变化幅度是多少？", 0))
        )
        assertTrue(plan.any { it.category == "统计数据与数据库" })
        assertTrue(plan.any { it.category == "企业与行业一手资料" })
    }

    @Test
    fun genericObjectiveStillProducesUsablePlan() {
        val plan = ResearchSourcePlanGenerator.generate("调查一个尚未明确领域的公共事件", emptyList())
        assertFalse(plan.isEmpty())
        assertTrue(plan.any { it.category == "主流新闻报道" || it.category == "政府与官方原始文件" })
    }

    @Test
    fun questionSignalsCanSelectAPlanWhenObjectiveIsBroad() {
        val question = ResearchQuestion(1, 1, "该国导弹试射的次数和型号是什么？", 0)
        val plan = ResearchSourcePlanGenerator.generate("调查某国近期情况", listOf(question))
        val military = plan.first { it.category == "军事与安全公开资料" }
        assertEquals(listOf(question.text), military.relatedQuestions)
    }

    @Test
    fun unrelatedQuestionsAreNotAttachedToMatchedSourceCategories() {
        val question = ResearchQuestion(1, 1, "当地学校招生情况如何？", 0)
        val plan = ResearchSourcePlanGenerator.generate("调查某国军事部署变化", listOf(question))
        val military = plan.first { it.category == "军事与安全公开资料" }
        assertTrue(military.relatedQuestions.isEmpty())
    }

    @Test
    fun blankObjectiveProducesNoPlan() {
        assertTrue(ResearchSourcePlanGenerator.generate("  ", emptyList()).isEmpty())
    }
}
