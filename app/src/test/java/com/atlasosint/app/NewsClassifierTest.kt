package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsClassifierTest {
    private fun classify(title: String, summary: String = "", body: String = "") =
        NewsClassifier.classifyArticle(title, summary, emptyList(), body).toSet()

    @Test fun trumpPolicyDocumentIsPolitical() {
        assertTrue("政治" in classify("特朗普发布新的政策文件"))
    }

    @Test fun juneFourthIsHistoricalDispute() {
        assertTrue("历史争议事件" in classify("六四事件相关历史资料再次受到关注"))
    }

    @Test fun courtVerdictIsJustice() {
        assertTrue("司法" in classify("最高法院作出最终判决"))
    }

    @Test fun centralBankRateDecisionIsEconomic() {
        assertTrue("经济与金融" in classify("央行宣布新的利率决定"))
    }

    @Test fun artificialIntelligenceBreakthroughIsTechnology() {
        assertTrue("科技与产业" in classify("人工智能技术取得重大突破"))
    }

    @Test fun militaryAirstrikeIsSecurity() {
        assertTrue("军事与安全" in classify("军方对目标发动空袭"))
    }

    @Test fun diplomaticSummitIsInternationalRelations() {
        assertTrue("国际关系" in classify("多国领导人举行外交峰会"))
    }

    @Test fun climateChangeIsEnvironment() {
        assertTrue("环境与气候" in classify("联合国发布气候变化报告"))
    }

    @Test fun infectiousDiseaseIsHealth() {
        assertTrue("健康与医学" in classify("新型病毒传播引发公共卫生关注"))
    }

    @Test fun schoolReformIsEducation() {
        assertTrue("教育、文化与体育" in classify("政府公布高等教育改革方案"))
    }

    @Test fun earthquakeIsDisaster() {
        assertTrue("灾害与事故" in classify("强烈地震导致多地建筑受损"))
    }

    @Test fun oilSupplyIsEnergy() {
        assertTrue("能源与资源" in classify("国际石油供应出现变化"))
    }

    @Test fun protestIsSocial() {
        assertTrue("社会与民生" in classify("民众举行抗议活动要求改善住房"))
    }

    @Test fun religionRelatedReportIsReligion() {
        assertTrue("宗教与社会" in classify("宗教自由组织发布年度报告"))
    }

    @Test fun fullRssBodyCanDisambiguateBeyondShortSummary() {
        val result = classify(
            "国际会议举行",
            "多国代表出席会议",
            "会议重点讨论人工智能、半导体产业与网络安全政策。"
        )
        assertTrue("科技与产业" in result)
    }

    @Test fun everyArticleGetsAtLeastOneCategory() {
        assertEquals(1, classify("一项鲜为人知的新公共议题").size)
    }

    @Test fun namedNewTopicIsCreatedWhenNoFixedRuleMatches() {
        val result = classify("多国签署全球海洋塑料污染治理协定")
        assertTrue(result.any { it.contains("协定") })
        assertTrue("其他公共议题" !in result)
    }

    @Test fun knownTopicIsReusedOnlyWhenItAppearsInHeadline() {
        val categories = NewsClassifier.classifyArticle(
            "当地选举结果公布",
            "报道顺带提及某个长期专题名称",
            listOf("某个长期专题"),
            ""
        )
        assertTrue("政治" in categories)
        assertTrue("某个长期专题" !in categories)
    }
}
