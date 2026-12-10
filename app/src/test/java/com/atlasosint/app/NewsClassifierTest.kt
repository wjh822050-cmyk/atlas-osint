package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsClassifierTest {
    private fun classify(title: String, summary: String = "", body: String = "") =
        NewsClassifier.classifyArticle(title, summary, emptyList(), body).toSet()

    @Test fun oneReportCanMatchMultipleSupportedCategories() {
        val result = classify("总统选举候选人提出芯片出口管制方案")
        assertTrue(result.contains("政治"))
        assertTrue(result.contains("科技与产业"))
        assertTrue(result.contains("经济与金融"))
    }

    @Test fun specificTopicCanMatchItsDomainWithoutInventingNewCategory() {
        assertEquals(setOf("科技与产业"), classify("生成式人工智能技术取得重大突破"))
        assertEquals(setOf("环境与气候"), classify("气候变化报告公布最新评估"))
    }

    @Test fun incidentalSummaryAndBodyMentionsCannotCreateCategories() {
        assertEquals(
            emptySet<String>(),
            classify(
                "总统出席慈善音乐晚会",
                "报道背景提到人工智能和半导体产业",
                "正文还顺带提到网络安全与气候变化。"
            )
        )
    }

    @Test fun genericWordsAloneAreNotEnough() {
        assertEquals(emptySet<String>(), classify("总统发表讲话"))
        assertEquals(emptySet<String>(), classify("经济问题引发关注"))
        assertEquals(emptySet<String>(), classify("科技发展受到关注"))
        assertEquals(emptySet<String>(), classify("环境问题持续受到关注"))
    }

    @Test fun twoClearlyNamedSubjectsCanMatchTwoCategories() {
        assertEquals(
            setOf("科技与产业", "环境与气候"),
            classify("人工智能与气候变化成为国际会议两大议题")
        )
    }

    @Test fun summaryAndBodyCanCorroborateButCannotInventHeadlineAbsentCategories() {
        assertEquals(
            setOf("环境与气候"),
            classify(
                "气候变化报告公布最新评估",
                "报告分析全球变暖与温室气体排放",
                "气候变化正在影响全球变暖趋势，并加剧温室气体排放问题。"
            )
        )
        assertEquals(emptySet<String>(), classify("国际会议举行", "讨论气候变化", "气候变化影响全球"))
    }

    @Test fun reusesAnExactExistingDomainCategory() {
        assertEquals(
            setOf("科技与产业"),
            NewsClassifier.classifyArticle(
                "人工智能技术取得重大突破",
                "",
                listOf("科技与产业", "政治"),
                ""
            ).toSet()
        )
    }

    @Test fun disasterCoverageMapsToTheExistingDomain() {
        assertEquals(setOf("灾害与事故"), classify("洪水灾害影响多个地区"))
    }

    @Test fun unrelatedOrVagueHeadlinesAreNotForcedIntoCategories() {
        assertEquals(emptySet<String>(), classify("某国推出全新的蓝色海洋倡议"))
        assertEquals(emptySet<String>(), classify("某地区签署全新的区域发展框架"))
        assertEquals(emptySet<String>(), classify("多国领导人举行会议"))
    }
}
