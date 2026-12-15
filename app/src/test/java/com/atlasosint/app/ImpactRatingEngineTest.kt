package com.atlasosint.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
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

        val frozenMismatches = mutableListOf<String>()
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

            if (expectedStatus != result.ratingStatus.wireValue) {
                frozenMismatches += "$id status expected=$expectedStatus actual=${result.ratingStatus.wireValue}"
            }
            if (expectedLevel.isJsonNull) {
                if (result.level != null) frozenMismatches += "$id level expected=null actual=${result.level}"
            } else if (expectedLevel.asInt != result.level) {
                frozenMismatches += "$id level expected=${expectedLevel.asInt} actual=${result.level}"
            }
            assertTrue("$id must explain the decision", result.reason.isNotBlank())
            assertTrue("$id must retain supporting article evidence", result.evidence.isNotBlank())
            assertTrue("$id must identify scope", result.scope.isNotBlank())
            assertTrue("$id must identify uncertainty", result.uncertainty.isNotBlank())
            assertTrue("$id must identify event status", result.eventStatus.isNotBlank())
            if (expectedStatus == "rated" && result.ratingStatus == ImpactRatingStatus.RATED) {
                assertTrue("$id level must be within 1..5", result.level != null && result.level in 1..5)
                assertFalse("$id label must not be empty", result.label.isBlank())
            }
        }
        assertTrue("Frozen acceptance mismatches: ${frozenMismatches.joinToString()}", frozenMismatches.isEmpty())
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
    fun genericReportingActionsDoNotEstablishARealizedImpact() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "政府公布公告并举行会议",
                content = "部门发布计划、调整日程并宣布后续安排，但没有说明任何已发生的实际后果。"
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

    @Test
    fun unrelatedNoImpactClauseDoesNotCancelConfirmedCrossBorderImpact() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响；另一个地区目前没有实际影响。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(4, result.level ?: -1)
        assertTrue(result.evidence.contains("多个国家出现持续能源供应中断"))
        assertFalse(result.evidence.contains("另一个地区目前没有实际影响"))
    }

    @Test
    fun laterNoCasualtyClauseDoesNotEraseConfirmedPowerOutage() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电力事故",
                content = "城市发生停电，医院备用电源正常，没有人员伤亡。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(2, result.level ?: -1)
    }

    @Test
    fun negatedOutageIsNotTreatedAsARealizedEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市供电风险",
                content = "目前没有发生停电，供电系统正常运行。"
            )
        )

        assertNotEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun negatedGlobalBreakdownDoesNotCreateLevelFiveEvidence() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "全球范围内多个行业持续严重中断",
                content = "全球社会运行没有受到灾难性影响，全球贸易和安全机制没有瓦解。"
            )
        )

        assertFalse(result.level == 5)
    }

    @Test
    fun futurePossibilityInSeparateClauseIsNotRealizedEvidence() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "专家评估未来可能发生重大供应中断",
                content = "专家预测未来可能造成严重影响，目前供应稳定，没有实际短缺。"
            )
        )

        assertEquals(ImpactRatingStatus.NOT_YET_REALIZED, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun ratedEvidenceContainsSupportingFactInsteadOfArticlePrefix() {
        val filler = "背景资料没有提供影响证据。".repeat(90)
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电力事故",
                content = filler + "一座城市发生停电，部分街区供电中断数小时。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertTrue(result.evidence.contains("一座城市发生停电"))
        assertFalse(result.evidence.contains("背景资料"))
    }

    @Test
    fun unrelatedEventsCannotCombineScopeSeverityAndCriticalInfrastructureIntoLevelFour() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多国举行例行会晤",
                content = "多国举行例行会晤；某地区电网严重瘫痪。"
            )
        )

        assertNotEquals(4, result.level)
        assertNull(result.level)
        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
    }

    @Test
    fun commaSeparatedUnrelatedEventsCannotCombineScopeAndSeverity() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多国举行例行会晤",
                content = "多国举行例行会晤，某地区电网严重瘫痪。"
            )
        )

        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
        assertNull(result.level)
    }

    @Test
    fun sameEventHeadlineAndBodyFactsCanBeEvaluatedTogether() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(4, result.level ?: -1)
    }

    @Test
    fun summaryFactsAreRetainedWhenSyndicatedContentIsPresent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "正文片段只介绍相关会议背景。",
                summary = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(4, result.level ?: -1)
        assertTrue(result.evidence.contains("多个国家出现持续能源供应中断"))
    }


    @Test
    fun unrelatedGenericConsequenceCannotBeAttachedToHeadlineEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家举行例行会晤",
                content = "工业生产和电网受到严重影响，多个行业持续收缩。"
            )
        )

        assertNotEquals(4, result.level)
        assertNotEquals(5, result.level)
        assertNull(result.level)
        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
    }


    @Test
    fun sharedBroadDomainDoesNotJoinIndependentEnergyAndGridEvents() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "另一国家出台能源供应政策；当地电网发生独立故障并造成局部停电。"
            )
        )

        assertNotEquals(4, result.level)
        assertNotEquals(5, result.level)
        assertNull(result.level)
        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
    }

    @Test
    fun sharedFinanceDomainDoesNotJoinSeparateMarketAndCourtEvents() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "金融机构支付系统中断",
                content = "另一案件由法院作出裁决，金融监管政策随后调整。"
            )
        )

        assertNotEquals(3, result.level)
        assertNotEquals(4, result.level)
        assertNull(result.level)
        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
    }


    @Test
    fun twoIndependentPowerOutagesCannotBorrowEachOthersScopeAndSeverity() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家发生停电",
                content = "另一地区电网停电，医院和公共服务持续受到严重影响，抢修困难。"
            )
        )

        assertNull(result.level)
        assertEquals(ImpactRatingStatus.INSUFFICIENT_EVIDENCE, result.ratingStatus)
    }

    @Test
    fun unrelatedGridConsequenceWithoutExplicitCausalReferenceIsNotJoined() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电网发生停电",
                content = "另一起城市电网停电；医院和公共服务受到严重影响，抢修困难。"
            )
        )

        assertNotEquals(4, result.level)
        assertTrue(result.level == null || result.level == 2)
    }

    @Test
    fun explicitlyReferencedFollowOnConsequenceCanBeJoinedToHeadlineEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电网中断",
                content = "该中断导致医院和公共服务持续受影响，抢修困难。"
            )
        )

        assertEquals(ImpactRatingStatus.RATED, result.ratingStatus)
        assertEquals(2, result.level ?: -1)
    }
    @Test
    fun humanLabeledRealNewsCasesMatchExpectedImpactAndEventStatus() {
        val fixture = javaClass.classLoader!!
            .getResourceAsStream("impact-rating/real-news-cases.json")!!
            .bufferedReader()
            .use { it.readText() }
        val cases = JsonParser.parseString(fixture).asJsonObject
            .getAsJsonArray("cases")

        assertEquals("The real-news fixture must contain 17 independently labeled cases", 17, cases.size())

        val mismatches = mutableListOf<String>()
        val coveredLevels = mutableSetOf<Int>()
        cases.forEach { element ->
            val case = element.asJsonObject
            val id = case.get("id").asString
            assertTrue("$id must cite an HTTPS source", case.get("sourceUrl").asString.startsWith("https://"))
            assertTrue("$id must have a human rationale", case.get("humanRationale").asString.isNotBlank())

            val result = ImpactRatingEngine.rate(
                ImpactArticle(
                    title = case.get("title").asString,
                    content = case.get("body").asString
                )
            )
            val expectedStatus = case.get("ratingStatus").asString
            val expectedLevel = case.get("expectedLevel")

            if (expectedStatus != result.ratingStatus.wireValue) {
                mismatches += "$id status expected=$expectedStatus actual=${result.ratingStatus.wireValue}"
            }
            if (expectedLevel.isJsonNull) {
                if (result.level != null) mismatches += "$id level expected=null actual=${result.level}"
            } else {
                val expected = expectedLevel.asInt
                if (result.level != expected) {
                    mismatches += "$id level expected=$expected actual=${result.level}"
                }
                coveredLevels += expected
            }
        }

        assertEquals("Real-world labels should cover levels 1 through 4", setOf(1, 2, 3, 4), coveredLevels)
        assertTrue(
            "Human-labeled real-news mismatches (do not change labels to fit the engine): ${mismatches.joinToString()}",
            mismatches.isEmpty()
        )
    }

    @Test
    fun negatedUnrelatedConsequencesDoNotEraseConfirmedEvents() {
        val limitedCyber = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "英国能源行业小规模网络攻击影响有限",
                content = "英国政府确认能源行业一个小规模目标遭网络攻击，官方评估称影响有限，未威胁能源供应；没有出现大范围停电或服务中断。"
            )
        )
        assertEquals(ImpactRatingStatus.RATED, limitedCyber.ratingStatus)
        assertEquals(1, limitedCyber.level)

        val globalEnergy = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "全球油气贸易发生严重中断",
                content = "全球范围内油气贸易发生严重中断，多个国家能源供应持续受影响；没有证据显示全球金融结算系统崩溃。"
            )
        )
        assertEquals(ImpactRatingStatus.RATED, globalEnergy.ratingStatus)
        assertEquals(4, globalEnergy.level)
    }

}
