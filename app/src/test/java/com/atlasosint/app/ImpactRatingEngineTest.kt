package com.atlasosint.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    @Test
    fun allSyntheticAcceptanceCasesReceiveAnImpactLevel() {
        val fixture = javaClass.classLoader!!
            .getResourceAsStream("impact-rating/impact-rating-cases.json")!!
            .bufferedReader()
            .use { it.readText() }
        val cases = JsonParser.parseString(fixture).asJsonObject.getAsJsonArray("cases")

        assertEquals("The frozen acceptance fixture must contain 34 cases", 34, cases.size())
        val mismatches = mutableListOf<String>()
        val coveredLevels = mutableSetOf<Int>()

        cases.forEach { element ->
            val case = element.asJsonObject
            val id = case.get("id").asString
            val result = ImpactRatingEngine.rate(
                ImpactArticle(
                    title = case.get("title").asString,
                    content = case.get("body").asString
                )
            )
            val expected = case.get("expectedLevel").asInt
            if (result.level != expected) {
                mismatches += "$id level expected=$expected actual=${result.level}"
            }
            if (result.ratingStatus != ImpactRatingStatus.RATED) {
                mismatches += "$id must return rated status, actual=${result.ratingStatus}"
            }
            val actualLevel = result.level
                ?: error("$id unexpectedly has no identifiable event to rate")
            assertTrue("$id level must be within 1..5", actualLevel in 1..5)
            assertFalse("$id label must not be empty", result.label.isBlank())
            assertTrue("$id must explain the decision", result.reason.isNotBlank())
            assertTrue("$id must retain supporting article text", result.evidence.isNotBlank())
            assertTrue("$id must identify scope", result.scope.isNotBlank())
            assertTrue("$id must identify verification status", result.verificationStatus.isNotBlank())
            assertTrue("$id must identify event status", result.eventStatus.isNotBlank())
            coveredLevels += actualLevel
        }

        assertEquals(setOf(1, 2, 3, 4, 5), coveredLevels)
        assertTrue("Synthetic acceptance mismatches: ${mismatches.joinToString()}", mismatches.isEmpty())
    }

    @Test
    fun unverifiedNationalCommunicationsCollapseStillReceivesLevelFour() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "报道声称全国通信系统瘫痪",
                content = "仅有匿名转述，无法确认影响范围、持续时间或事实真伪。"
            )
        )

        assertEquals(4, result.level)
        assertEquals("未独立核实", result.verificationStatus)
        assertEquals("报道声称/尚未核实", result.eventStatus)
        assertTrue(result.reason.contains("报道所述") || result.reason.contains("声称"))
        assertFalse(result.label.contains("待核实"))
    }

    @Test
    fun humanLabeledRealNewsCasesReceiveImpactLevelsRegardlessOfEventStage() {
        val fixture = javaClass.classLoader!!
            .getResourceAsStream("impact-rating/real-news-cases.json")!!
            .bufferedReader()
            .use { it.readText() }
        val cases = JsonParser.parseString(fixture).asJsonObject.getAsJsonArray("cases")

        assertEquals("The real-news fixture must contain 18 independently labeled cases", 18, cases.size())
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
            val expected = case.get("expectedLevel").asInt
            if (result.level != expected) {
                mismatches += "$id level expected=$expected actual=${result.level}"
            }
            if (result.ratingStatus != ImpactRatingStatus.RATED) {
                mismatches += "$id status expected=rated actual=${result.ratingStatus}"
            }
            assertTrue("$id level must be within 1..5", result.requireLevel() in 1..5)
            assertTrue("$id verification status must be present", result.verificationStatus.isNotBlank())
            assertTrue("$id event status must be present", result.eventStatus.isNotBlank())
            coveredLevels += result.requireLevel()
        }

        assertEquals(setOf(1, 2, 3, 4, 5), coveredLevels)
        assertTrue(
            "Real-news mismatches (do not change labels to fit the engine): ${mismatches.joinToString()}",
            mismatches.isEmpty()
        )
    }

    @Test
    fun confirmedImpactIsNotDowngradedByASeparateFuturePrediction() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断已发生",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。专家预测未来还可能扩大。"
            )
        )
        assertEquals(4, result.level)
        assertEquals("已发生（另含预测）", result.eventStatus)
    }

    @Test
    fun globalRiskPredictionDoesNotBecomeARealizedLevelFiveEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "专家预测全球金融危机风险上升",
                content = "专家预测未来可能出现冲击，目前支付系统正常，没有实际影响。"
            )
        )
        assertTrue(result.requireLevel() in 1..3)
        assertEquals("预测", result.eventStatus)
    }

    @Test
    fun isolatedNuclearThreatDoesNotReceiveLevelFive() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "核威胁升级",
                content = "官员称不排除使用核武器，目前没有军事行动，也没有实际破坏。"
            )
        )
        assertTrue(result.requireLevel() in 1..2)
        assertEquals("威胁/表态", result.eventStatus)
    }

    @Test
    fun aVagueUnidentifiedEventIsNotInventedAsLevelOne() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "某项事件已经发生",
                content = "报道只确认事件发生，没有说明具体事件、实际影响范围、持续时间或后果。"
            )
        )
        assertEquals(ImpactRatingStatus.MATERIAL_INSUFFICIENT, result.ratingStatus)
        assertEquals(null, result.level)
        assertEquals("暂无可评级材料", result.label)
    }

    @Test
    fun genericReportingActionsDoNotCreateHighImpact() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "政府公布公告并举行会议",
                content = "部门发布计划、调整日程并宣布后续安排，但没有说明任何已发生的实际后果。"
            )
        )
        assertEquals(1, result.level)
    }

    @Test
    fun negatedOutageIsNotTreatedAsAnActualOutage() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市供电风险",
                content = "目前没有发生停电，供电系统正常运行。"
            )
        )
        assertTrue(result.requireLevel() in 1..2)
        assertTrue(result.eventStatus.contains("未发生") || result.reason.contains("没有发生"))
    }

    @Test
    fun negatedGlobalBreakdownDoesNotCreateLevelFiveEvidence() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "全球范围内多个行业持续严重中断",
                content = "全球社会运行没有受到灾难性影响，全球贸易和安全机制没有瓦解。"
            )
        )
        assertTrue(result.requireLevel() < 5)
    }

    @Test
    fun unrelatedEventsCannotCombineScopeAndSeverityIntoLevelFour() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多国举行例行会晤",
                content = "多国举行例行会晤；某地区电网严重瘫痪。"
            )
        )
        assertTrue(result.requireLevel() < 4)
    }

    @Test
    fun unrelatedBodyConsequencesCannotBeAttachedToHeadlineEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家举行例行会晤",
                content = "工业生产和电网受到严重影响，多个行业持续收缩。"
            )
        )
        assertTrue(result.requireLevel() <= 2)
    }

    @Test
    fun headlineAndBodyFactsAboutTheSameEventCanBeEvaluatedTogether() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。"
            )
        )
        assertEquals(4, result.level)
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
        assertEquals(4, result.level)
        assertTrue(result.evidence.contains("多个国家出现持续能源供应中断"))
    }

    @Test
    fun unrelatedNoImpactClauseDoesNotCancelASeparateConfirmedImpact() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响；另一个地区目前没有实际影响。"
            )
        )
        assertEquals(4, result.level)
        assertTrue(result.evidence.contains("多个国家出现持续能源供应中断"))
        assertFalse(result.evidence.contains("另一个地区目前没有实际影响"))
    }

    @Test
    fun localPowerOutageRemainsLimitedWhenNoBroaderEffectsAreDescribed() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电力事故",
                content = "城市发生停电，医院备用电源正常，没有人员伤亡。"
            )
        )
        assertEquals(2, result.level)
    }

    @Test
    fun explicitFollowOnConsequencesCanBeJoinedToTheHeadlineEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电网中断",
                content = "该中断导致医院和公共服务持续受影响，抢修困难。"
            )
        )
        assertTrue(result.requireLevel() in 2..3)
    }

    @Test
    fun emptyOrUnidentifiableMaterialIsNotInventedAsLevelOne() {
        val empty = ImpactRatingEngine.rate(ImpactArticle(title = "", summary = "", content = ""))
        assertEquals(ImpactRatingStatus.MATERIAL_INSUFFICIENT, empty.ratingStatus)
        assertEquals(null, empty.level)
        assertEquals("暂无可评级材料", empty.label)
        assertFalse(empty.label.contains("待核实"))

        val unrelated = ImpactRatingEngine.rate(
            ImpactArticle(title = "市场观察", content = "评论员讨论未来趋势，但没有描述具体事件。")
        )
        assertEquals(ImpactRatingStatus.MATERIAL_INSUFFICIENT, unrelated.ratingStatus)
        assertEquals(null, unrelated.level)
    }

    @Test
    fun unrelatedVerificationClaimDoesNotUpgradePrimaryEventVerification() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "报道声称全国通信系统瘫痪",
                content = "仅有匿名转述，无法确认影响范围。另一起事件已由官方确认。"
            )
        )
        assertEquals("未独立核实", result.verificationStatus)
        assertEquals(4, result.level)
    }

    @Test
    fun nearbyOfficialConfirmationIsRetainedForThePrimaryEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "全国通信系统瘫痪",
                content = "政府官方确认全国通信系统发生大范围中断。"
            )
        )
        assertEquals("报道明确提及确认信息", result.verificationStatus)
        assertEquals(4, result.level)
    }

    @Test
    fun evidenceTextContainsSupportingFactsInsteadOfOnlyAnArticlePrefix() {
        val filler = "背景资料没有提供影响证据。".repeat(90)
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "城市电力事故",
                content = filler + "一座城市发生停电，部分街区供电中断数小时。"
            )
        )
        assertTrue(result.evidence.contains("一座城市发生停电"))
        assertFalse(result.evidence.contains("背景资料"))
    }

    @Test
    fun linkedBodySentencesAggregateScopeSeverityAndDurationForOneEvent() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家能源供应中断",
                content = "多个国家能源供应中断已持续数周。该中断导致工业生产和居民生活受到严重影响。"
            )
        )

        assertEquals(4, result.level)
        assertTrue(result.evidence.contains("多个国家能源供应中断"))
        assertTrue(result.evidence.contains("严重影响"))
        assertTrue(result.reason.contains("跨国") || result.reason.contains("区域"))
    }

    @Test
    fun unrelatedBodyEventsDoNotAggregateTheirScopeAndSeverity() {
        val result = ImpactRatingEngine.rate(
            ImpactArticle(
                title = "多个国家举行例行会晤",
                content = "某地区能源供应中断。另一个地区的工业生产受到严重影响。"
            )
        )

        assertTrue(result.requireLevel() < 4)
    }

    private fun ImpactRating.requireLevel(): Int =
        level ?: error("Expected a numeric impact level, got status=$ratingStatus")
}
