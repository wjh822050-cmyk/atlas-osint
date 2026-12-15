package com.atlasosint.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    @Test
    fun allFrozenAcceptanceCasesMatchTheirExpectedLevelAndStatus() {
        val fixture = javaClass.classLoader!!
            .getResourceAsStream("impact-rating/impact-rating-cases.json")!!
            .bufferedReader()
            .use { it.readText() }
        val cases = JsonParser.parseString(fixture).asJsonObject
            .getAsJsonArray("cases")

        assertEquals("The frozen acceptance fixture must contain 34 cases", 34, cases.size())

        cases.forEach { element ->
            val case = element.asJsonObject
            val id = case.get("id").asString
            val result = ImpactRatingEngine.rate(
                ImpactArticle(
                    title = case.get("title").asString,
                    content = case.get("body").asString
                )
            )
            val expectedStatus = case.get("ratingStatus").asString
            val expectedLevel = case.get("expectedLevel")

            assertEquals("$id ratingStatus", expectedStatus, result.ratingStatus.wireValue)
            if (expectedLevel.isJsonNull) {
                assertNull("$id must not receive a numeric level", result.level)
            } else {
                assertEquals("$id level", expectedLevel.asInt, result.level ?: -1)
            }
            assertTrue("$id must explain the decision", result.reason.isNotBlank())
            assertTrue("$id must retain supporting article evidence", result.evidence.isNotBlank())
            assertTrue("$id must identify scope", result.scope.isNotBlank())
            assertTrue("$id must identify uncertainty", result.uncertainty.isNotBlank())
            assertTrue("$id must identify event status", result.eventStatus.isNotBlank())
            if (expectedStatus == "rated") {
                assertTrue("$id level must be within 1..5", result.level != null && result.level in 1..5)
                assertFalse("$id label must not be empty", result.label.isBlank())
            } else {
                assertNull("$id unrated status must have null level", result.level)
            }
        }
    }

    @Test
    fun isolatedNuclearThreatDoesNotReceiveAnImpactLevel() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "核威胁升级",
                content = "官员称不排除使用核武器，目前没有军事行动，也没有实际破坏。"
            )
        )

        assertEquals(ImpactRatingStatus.NOT_YET_REALIZED, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun globalRiskPredictionDoesNotBecomeARealizedLevelFiveEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "专家预测全球金融危机风险上升",
                content = "专家预测未来可能出现冲击，目前支付系统正常，没有实际影响。"
            )
        )

        assertEquals(ImpactRatingStatus.NOT_YET_REALIZED, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun confirmedImpactIsNotDowngradedByASeparateFuturePrediction() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断已发生",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。专家预测未来还可能扩大。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(4, result.level ?: -1)
    }

    @Test
    fun vagueRealizedEventIsNotAutomaticallyRatedLevelOne() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "某项事件已经发生",
                content = "报道只确认事件发生，没有说明实际影响范围、持续时间或后果。"
            )
        )

        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun emptyArticleIsNotSilentlyDowngradedToLevelOne() {
        val result = ImpactRatingEngine.rate(ImpactArticle(title = "", content = ""))

        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
        assertNull(result.level)
        assertNotNull(result.reason)
    }
}
