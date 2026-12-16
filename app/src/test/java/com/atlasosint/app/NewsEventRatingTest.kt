package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsEventRatingTest {
    @Test fun nuclearWarIsLevelFive() {
        assertEquals(5, NewsEventRating.classify("核战争爆发").level)
    }

    @Test fun globalFinancialCollapseIsLevelFive() {
        assertEquals(5, NewsEventRating.classify("全球金融体系崩溃").level)
    }

    @Test fun fullScaleWarIsLevelFour() {
        assertEquals(4, NewsEventRating.classify("全面战争爆发").level)
    }

    @Test fun successfulCoupIsLevelFour() {
        assertEquals(4, NewsEventRating.classify("军方发动政变成功，政府垮台").level)
    }

    @Test fun crossBorderMissileAttackIsLevelFour() {
        assertEquals(4, NewsEventRating.classify("某国发动跨境导弹袭击").level)
    }

    @Test fun nationalCommunicationsFailureIsLevelFour() {
        assertEquals(4, NewsEventRating.classify("全国通信网络瘫痪，多个主要城市断网").level)
    }

    @Test fun nationalElectionIsLevelThree() {
        assertEquals(3, NewsEventRating.classify("全国大选结果公布").level)
    }

    @Test fun majorCentralBankDecisionIsLevelThree() {
        assertEquals(3, NewsEventRating.classify("该国央行宣布下调基准利率").level)
    }

    @Test fun ceasefireAgreementIsLevelThree() {
        assertEquals(3, NewsEventRating.classify("两国政府正式签署停火协议").level)
    }

    @Test fun internationalSanctionsAreLevelThree() {
        assertEquals(3, NewsEventRating.classify("欧盟宣布对某国实施新制裁").level)
    }

    @Test fun nationwideMassProtestIsLevelThree() {
        assertEquals(3, NewsEventRating.classify("多个省份爆发大规模抗议活动").level)
    }

    @Test fun localFatalIncidentIsNotAutomaticallyHigh() {
        assertEquals(2, NewsEventRating.classify("清真寺枪击造成1死2伤，现场多人被捕").level)
    }

    @Test fun casualtyCountsChangeTheGradeByScale() {
        assertEquals(2, NewsEventRating.classify("地方工厂爆炸造成2人受伤").level)
        assertEquals(3, NewsEventRating.classify("工厂爆炸造成15人死亡").level)
        assertEquals(4, NewsEventRating.classify("工厂爆炸造成120人死亡").level)
        assertEquals(5, NewsEventRating.classify("工厂爆炸造成1200人死亡").level)
    }

    @Test fun plannedWarIsNotRatedAsAnOccurredWar() {
        assertEquals(2, NewsEventRating.classify("某国计划发动全面战争").level)
        assertEquals(2, NewsEventRating.classify("某国威胁可能发动全面战争").level)
    }

    @Test fun completedEventInBodyOverridesFutureWordingInHeadline() {
        assertEquals(4, NewsEventRating.classify(
            "某国可能发动全面战争",
            "报道同时指出，该国军队已经入侵邻国并造成大规模破坏。"
        ).level)
    }

    @Test fun negatedEventIsNotCountedAsAnActualImpact() {
        assertEquals(2, NewsEventRating.classify("全国电网没有瘫痪，局部供电已恢复").level)
    }

    @Test fun fullArticleBodyIsIncludedInAssessment() {
        assertEquals(4, NewsEventRating.classify(
            "工厂发生严重事故",
            "事故原因正在调查。",
            "官方确认爆炸造成120人死亡，周边多个城镇疏散。"
        ).level)
    }

    @Test fun crossDomainPublicEventsAreNotLimitedToMilitaryAndPolitics() {
        assertEquals(3, NewsEventRating.classify("多个省份遭受严重洪灾").level)
        assertEquals(3, NewsEventRating.classify("全国学校宣布停课，教育系统启动应急安排").level)
        assertEquals(3, NewsEventRating.classify("重大环境污染事件导致多个地区启动疏散").level)
    }

    @Test fun historicalAtrocityIsNotDowngradedBecauseItIsHistorical() {
        assertEquals(4, NewsEventRating.classify("历史资料揭示南京大屠杀的更多证据").level)
    }

    @Test fun routineProductAnnouncementIsLevelOne() {
        assertEquals(1, NewsEventRating.classify("某公司发布新款智能手机").level)
    }

    @Test fun localCourtInvestigationRemainsLimited() {
        assertEquals(2, NewsEventRating.classify("当地警方逮捕5名嫌疑人，检方启动调查").level)
    }

    @Test fun unknownConcreteReportDoesNotBecomeExtremeOrEmpty() {
        val rating = NewsEventRating.classify("地方公共服务调整方案公布")
        assertTrue(rating.level in 1..5)
        assertEquals(2, rating.level)
        assertTrue(rating.rationale.contains("影响"))
    }

    @Test fun rationaleExplainsTheContentSignals() {
        val rating = NewsEventRating.classify("全国通信网络瘫痪，多个主要城市断网")
        assertEquals(4, rating.level)
        assertTrue(rating.evidence.isNotBlank())
        assertTrue(rating.rationale.contains("关键基础设施"))
    }

    @Test fun allFiveLabelsAreChinese() {
        assertEquals("极高", NewsEventRating.classify("核战争爆发").label)
        assertEquals("高", NewsEventRating.classify("全面战争爆发").label)
        assertEquals("中等", NewsEventRating.classify("全国大选结果公布").label)
        assertEquals("低", NewsEventRating.classify("当地警方逮捕5名嫌疑人").label)
        assertEquals("极低", NewsEventRating.classify("某公司发布新款智能手机").label)
    }
}
