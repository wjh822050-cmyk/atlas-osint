package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsClassifierTest {
    private fun classify(title: String, summary: String = "", body: String = "") =
        NewsClassifier.classifyArticle(title, summary, emptyList(), body)

    @Test fun eachArticleGetsAtMostOneSpecificTopic() {
        val result = classify("人工智能技术取得重大突破")
        assertEquals(1, result.size)
        assertEquals("主题：人工智能", result.single())
    }

    @Test fun trumpPolicyDocumentKeepsNamedSubject() {
        val result = classify("特朗普发布新的政策文件")
        assertEquals(listOf("主题：特朗普政策文件"), result)
    }

    @Test fun juneFourthIsClassifiedByItsSpecificEventName() {
        assertEquals(listOf("主题：六四事件"), classify("六四事件相关历史资料再次受到关注"))
    }

    @Test fun namedAgreementCreatesSpecificTopicCategory() {
        assertEquals(listOf("主题：北极航道管理协定"), classify("北极航道管理协定正式签署"))
    }

    @Test fun equivalentNamedTopicReusesExistingCategoryFingerprint() {
        val result = NewsClassifier.classifyArticle(
            "北极航道管理协定正式签署", "", listOf("主题：北极航道协定")
        )
        assertEquals(listOf("主题：北极航道协定"), result)
    }

    @Test fun courtDecisionUsesSpecificPhraseInsteadOfJusticeDomain() {
        assertEquals(listOf("主题：法院判决"), classify("最高法院作出最终法院判决"))
    }

    @Test fun rateDecisionUsesSpecificPhraseInsteadOfEconomyDomain() {
        assertEquals(listOf("主题：利率决定"), classify("央行宣布新的利率决定"))
    }

    @Test fun militaryReportUsesSpecificActionInsteadOfSecurityDomain() {
        assertEquals(listOf("主题：空袭"), classify("军方对目标发动空袭"))
    }

    @Test fun climateReportUsesSpecificTopicInsteadOfEnvironmentDomain() {
        assertEquals(listOf("主题：气候变化"), classify("联合国发布气候变化报告"))
    }

    @Test fun infectiousDiseaseReportUsesSpecificTopic() {
        assertEquals(listOf("主题：病毒传播"), classify("新型病毒传播引发公共卫生关注"))
    }

    @Test fun earthquakeReportUsesSpecificEvent() {
        assertEquals(listOf("主题：地震"), classify("强烈地震导致多地建筑受损"))
    }

    @Test fun genericDiplomaticSummitDoesNotBecomeBroadTopic() {
        assertEquals(emptyList<String>(), classify("多国领导人举行外交峰会"))
    }

    @Test fun vagueHeadlineDoesNotInventTopic() {
        assertEquals(emptyList<String>(), classify("北极地区近期出现新情况"))
    }

    @Test fun incidentalSummaryAndBodyMentionsDoNotAddTopics() {
        val result = classify(
            "政府公布新的选举安排",
            "报道背景提到人工智能和半导体产业",
            "正文还顺带提到网络安全与气候变化。"
        )
        assertEquals(1, result.size)
        assertEquals("主题：选举安排", result.single())
    }

    @Test fun genericPresidentMentionDoesNotBecomePoliticsTopic() {
        assertEquals(emptyList<String>(), classify("总统出席慈善音乐晚会"))
    }

    @Test fun genericNewPolicyWordingDoesNotBecomeGenericTopic() {
        assertEquals(emptyList<String>(), classify("政府出台新的政策文件"))
    }
}
