package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsEventRatingTest {
    @Test fun massCasualtyIndustrialExplosionIsCritical() {
        val result = NewsEventRating.classify(
            "塞尔维亚炸药厂爆炸增至11死逾1600伤当局调查事故原因"
        )
        assertEquals(5, result.level)
        assertEquals("极高", result.label)
    }

    @Test fun fatalReligiousSiteShootingIsHigh() {
        val result = NewsEventRating.classify("清真寺枪击造成1死2伤，现场冲突多人被捕")
        assertEquals(4, result.level)
        assertEquals("高", result.label)
    }

    @Test fun seriouslyIllHeadOfStateIsHigh() {
        assertEquals(4, NewsEventRating.classify("尼加拉瓜总统病情严重住院").level)
    }

    @Test fun nationalRunoffElectionIsModerate() {
        assertEquals(3, NewsEventRating.classify("路易斯安那州联邦众议院决选结果公布").level)
    }

    @Test fun federalCourtActionAffectingPresidentialProjectIsModerate() {
        assertEquals(3, NewsEventRating.classify("联邦法官阻止总统华盛顿高尔夫球场改造计划").level)
    }

    @Test fun majorUniversityResearchCenterClosureIsModerate() {
        assertEquals(3, NewsEventRating.classify("浙江大学撤销基督教与跨文化研究中心").level)
    }

    @Test fun militaryDeploymentIsModerate() {
        assertEquals(3, NewsEventRating.classify("国防部宣布扩大边境军事部署").level)
    }

    @Test fun centralBankPolicyChangeIsModerate() {
        assertEquals(3, NewsEventRating.classify("某国央行宣布下调基准利率").level)
    }

    @Test fun diplomaticAgreementIsModerate() {
        assertEquals(3, NewsEventRating.classify("两国政府签署停火协议").level)
    }

    @Test fun nationalSecurityInvestigationIsModerate() {
        assertEquals(3, NewsEventRating.classify("国家安全委员会启动网络攻击调查").level)
    }

    @Test fun routineArrestIsLow() {
        assertEquals(2, NewsEventRating.classify("当地警方逮捕5名嫌疑人").level)
    }

    @Test fun routineProductAnnouncementIsMinimal() {
        assertEquals(1, NewsEventRating.classify("某公司发布新款智能手机").level)
    }

    @Test fun casualtyNumbersWithoutAnIncidentHeadlineDoNotInflateRating() {
        assertEquals(2, NewsEventRating.classify("年度报告回顾全球伤亡统计，累计1600人受伤").level)
    }

    @Test fun emptyHeadlineIsMinimal() {
        assertEquals(1, NewsEventRating.classify("").level)
    }
}
