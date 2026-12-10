package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsClassifierTest {
    private fun classify(title: String, summary: String = "", body: String = "") =
        NewsClassifier.classifyArticle(title, summary, emptyList(), body)

    @Test fun mapsDifferentWordingToCanonicalAiTopic() {
        assertEquals(listOf("主题：人工智能技术"), classify("人工智能技术取得重大突破"))
        assertEquals(listOf("主题：人工智能技术"), classify("生成式人工智能应用持续发展"))
        assertEquals(listOf("主题：人工智能技术"), classify("大型语言模型推出新版本"))
    }

    @Test fun mapsSpecificAgreementToMaintainedCanonicalTopic() {
        assertEquals(listOf("主题：北极航道管理协定"), classify("北极航道管理协定正式签署"))
        assertEquals(listOf("主题：北极航道管理协定"), classify("北极航道协定进入实施阶段"))
    }

    @Test fun mapsCentralBankRateDecisionToCanonicalTopic() {
        assertEquals(listOf("主题：央行利率政策"), classify("央行宣布新的利率决定"))
        assertEquals(listOf("主题：央行利率政策"), classify("央行决定调整基准利率"))
    }

    @Test fun mapsCourtDecisionToCanonicalTopic() {
        assertEquals(listOf("主题：最高法院裁决"), classify("最高法院作出最终判决"))
    }

    @Test fun mapsSpecificHistoricalEvents() {
        assertEquals(listOf("主题：六四事件"), classify("六四事件相关历史资料再次受到关注"))
        assertEquals(listOf("主题：文化大革命"), classify("文化大革命历史档案公布"))
    }

    @Test fun choosesOnlyOneCoreTopic() {
        assertEquals(listOf("主题：人工智能技术"), classify("人工智能技术研发取得进展"))
    }

    @Test fun incidentalSummaryAndBodyMentionsCannotCreateCategories() {
        assertEquals(
            emptyList<String>(),
            classify(
                "总统出席慈善音乐晚会",
                "报道背景提到人工智能和半导体产业",
                "正文还顺带提到网络安全与气候变化。"
            )
        )
    }

    @Test fun incidentalHeadlineContextDoesNotCreateBroadDomainCategory() {
        assertEquals(emptyList<String>(), classify("政府出台新的政策文件"))
        assertEquals(emptyList<String>(), classify("多国领导人举行外交峰会"))
        assertEquals(emptyList<String>(), classify("北极地区近期出现新情况"))
    }

    @Test fun broadKeywordsAloneAreNotEnough() {
        assertEquals(emptyList<String>(), classify("总统发表讲话"))
        assertEquals(emptyList<String>(), classify("经济问题引发关注"))
        assertEquals(emptyList<String>(), classify("科技发展受到关注"))
        assertEquals(emptyList<String>(), classify("环境问题持续受到关注"))
    }

    @Test fun unrelatedHeadlineTopicsAreRejectedAsAmbiguous() {
        assertEquals(
            emptyList<String>(),
            classify("人工智能与气候变化成为国际会议两大议题")
        )
    }

    @Test fun summaryAndBodyOnlyCorroborateHeadlineEvidence() {
        assertEquals(
            listOf("主题：气候变化"),
            classify(
                "气候变化报告公布最新评估",
                "报告分析全球变暖与温室气体排放",
                "气候变化正在影响海平面。"
            )
        )
        assertEquals(emptyList<String>(), classify("国际会议举行", "讨论气候变化", "气候变化影响全球"))
    }

    @Test fun reusesOnlyAnExactCanonicalExistingCategory() {
        val result = NewsClassifier.classifyArticle(
            "人工智能技术取得重大突破",
            "",
            listOf("主题：人工智能技术", "主题：人工智能"),
            ""
        )
        assertEquals(listOf("主题：人工智能技术"), result)
    }

    @Test fun doesNotMergeDifferentTopicsUsingLooseFingerprintSimilarity() {
        val result = NewsClassifier.classifyArticle(
            "洪水灾害影响多个地区",
            "",
            listOf("主题：地震灾害"),
            ""
        )
        assertEquals(listOf("主题：洪水灾害"), result)
    }

    @Test fun unsupportedNamedTopicsRemainUnclassifiedInsteadOfCopyingHeadlineText() {
        assertEquals(emptyList<String>(), classify("某国推出全新的蓝色海洋倡议"))
        assertEquals(emptyList<String>(), classify("某地区签署全新的区域发展框架"))
    }
}
