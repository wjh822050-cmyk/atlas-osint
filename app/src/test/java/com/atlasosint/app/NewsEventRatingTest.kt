package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsEventRatingTest {
    @Test fun massCasualtyIndustrialExplosionIsVeryHigh() {
        assertEquals(5, NewsEventRating.classify("塞尔维亚炸药厂爆炸增至11死逾1600伤，当局调查事故原因").level)
    }

    @Test fun catastrophicWarIsVeryHigh() {
        assertEquals(5, NewsEventRating.classify("核战争爆发").level)
    }

    @Test fun largeScaleConflictIsHigh() {
        assertEquals(4, NewsEventRating.classify("全面战争爆发").level)
    }

    @Test fun successfulCoupIsHigh() {
        assertEquals(4, NewsEventRating.classify("军方发动政变成功，政府垮台").level)
    }

    @Test fun localFatalShootingRemainsLow() {
        assertEquals(2, NewsEventRating.classify("清真寺枪击造成1死2伤，现场多人被捕").level)
    }

    @Test fun nationalElectionResultIsModerate() {
        assertEquals(3, NewsEventRating.classify("全国大选结果公布").level)
    }

    @Test fun localElectionIsLow() {
        assertEquals(2, NewsEventRating.classify("路易斯安那州联邦众议院地方选区决选结果公布").level)
    }

    @Test fun localCourtActionIsLow() {
        assertEquals(2, NewsEventRating.classify("联邦法官阻止总统华盛顿高尔夫球场改造计划").level)
    }

    @Test fun researchCenterClosureIsLow() {
        assertEquals(2, NewsEventRating.classify("浙江大学撤销基督教与跨文化研究中心").level)
    }

    @Test fun limitedBorderDeploymentIsLow() {
        assertEquals(2, NewsEventRating.classify("国防部宣布扩大边境军事部署").level)
    }

    @Test fun nationalCentralBankRateChangeIsModerate() {
        assertEquals(3, NewsEventRating.classify("某国央行宣布下调基准利率").level)
    }

    @Test fun signedCeasefireAgreementIsModerate() {
        assertEquals(3, NewsEventRating.classify("两国政府签署停火协议").level)
    }

    @Test fun governmentSignedCeasefireAgreementIsModerate() {
        assertEquals(3, NewsEventRating.classify("双方政府签署停火协议").level)
    }

    @Test fun routineSecurityInvestigationIsLow() {
        assertEquals(2, NewsEventRating.classify("国家安全委员会启动网络攻击调查").level)
    }

    @Test fun routineArrestIsLow() {
        assertEquals(2, NewsEventRating.classify("当地警方逮捕5名嫌疑人").level)
    }

    @Test fun futureThreatIsNotAnAccomplishedCatastrophe() {
        assertEquals(2, NewsEventRating.classify("某国威胁可能发动全面战争").level)
    }

    @Test fun casualtyCountsInSummaryAreIncluded() {
        assertEquals(4, NewsEventRating.classify("工厂发生爆炸", "官方确认事故造成120人死亡。").level)
    }

    @Test fun casualtyStatisticsWithoutIncidentAreNotUsed() {
        assertEquals(2, NewsEventRating.classify("年度报告回顾全球伤亡统计，累计1600人受伤").level)
    }

    @Test fun routineProductAnnouncementIsMinimal() {
        assertEquals(1, NewsEventRating.classify("某公司发布新款智能手机").level)
    }

    @Test fun fullArticleContentIsUsed() {
        assertEquals(4, NewsEventRating.classify(
            "工厂发生严重事故", "事故原因正在调查。",
            "官方确认爆炸造成120人死亡，周边多个城镇疏散。"
        ).level)
    }

    @Test fun nationalCabinetReshuffleIsModerate() {
        assertEquals(3, NewsEventRating.classify("总统宣布内阁改组").level)
        assertEquals(3, NewsEventRating.classify("该国总统宣布内阁改组").level)
    }

    @Test fun primeMinisterCabinetReshuffleIsModerate() {
        assertEquals(3, NewsEventRating.classify("总理宣布内阁改组").level)
    }

    @Test fun internationalSanctionsDecisionIsModerate() {
        assertEquals(3, NewsEventRating.classify("欧盟宣布对某国实施新制裁").level)
    }

    @Test fun crossBorderMissileStrikeIsHigh() {
        assertEquals(4, NewsEventRating.classify("某国发动跨境导弹袭击").level)
    }

    @Test fun nationalBudgetIsModerate() {
        assertEquals(3, NewsEventRating.classify("政府公布新一年度国家财政预算案").level)
    }

    @Test fun nationalGovernanceChangesAreNotDefaultedToLow() {
        assertEquals(3, NewsEventRating.classify("该国议会宣布解散").level)
        assertEquals(4, NewsEventRating.classify("政府宣布全国进入紧急状态").level)
    }

    @Test fun strategicInternationalActionsAreHigh() {
        assertEquals(4, NewsEventRating.classify("北约启动集体防御机制").level)
        assertEquals(4, NewsEventRating.classify("多个国家宣布断绝外交关系").level)
    }

    @Test fun majorEconomicShocksAreHigh() {
        assertEquals(4, NewsEventRating.classify("该国宣布实施资本管制").level)
        assertEquals(4, NewsEventRating.classify("全国性银行危机蔓延，多家主要银行倒闭").level)
    }

    @Test fun regionalWarIsHighButRoutineMilitaryExerciseIsLow() {
        assertEquals(4, NewsEventRating.classify("地区战争爆发，多国卷入武装冲突").level)
        assertEquals(2, NewsEventRating.classify("边境地区举行小规模军事演习").level)
    }

    @Test fun unknownHeadlineDefaultsToLow() {
        assertEquals(2, NewsEventRating.classify("一项地方公共服务调整").level)
    }

    @Test fun emptyHeadlineIsMinimal() {
        assertEquals(1, NewsEventRating.classify("").level)
    }

    @Test fun futureWarningDoesNotDowngradeCompletedHighImpactIncident() {
        assertEquals(4, NewsEventRating.classify(
            "工厂爆炸造成120人死亡",
            "救援仍在进行，官员预计事故影响可能进一步扩大。"
        ).level)
    }

    @Test fun futurePossibilityDoesNotDowngradeCompletedCrossBorderAttack() {
        assertEquals(4, NewsEventRating.classify(
            "某国发动跨境导弹袭击", "有关方面警告，局势可能进一步升级。"
        ).level)
    }

    @Test fun explicitlyPlannedWarIsNotTreatedAsOccurred() {
        assertEquals(2, NewsEventRating.classify("某国计划发动全面战争").level)
    }

    @Test fun nationwideBlackoutOutranksLocalPowerOutage() {
        assertEquals(2, NewsEventRating.classify("某市局部停电，供电部门正在抢修").level)
        assertEquals(4, NewsEventRating.classify("全国大范围停电，多个主要城市电网瘫痪").level)
    }

    @Test fun sameMilitaryTopicGetsDifferentLevelsByScale() {
        assertEquals(2, NewsEventRating.classify("边境地区举行小规模军事演习").level)
        assertEquals(4, NewsEventRating.classify("某国发动跨境导弹袭击").level)
        assertEquals(4, NewsEventRating.classify("全面战争爆发").level)
    }

    @Test fun casualtiesSeparateLocalAndMassCasualtyIncidents() {
        assertEquals(2, NewsEventRating.classify("地方工厂爆炸造成2人受伤").level)
        assertEquals(3, NewsEventRating.classify("工厂爆炸造成15人死亡").level)
        assertEquals(4, NewsEventRating.classify("工厂爆炸造成120人死亡").level)
        assertEquals(5, NewsEventRating.classify("工厂爆炸造成1200人死亡").level)
    }

    @Test fun economicSystemCollapseIsVeryHigh() {
        assertEquals(5, NewsEventRating.classify("该国金融体系崩溃").level)
    }

    @Test fun nationalElectionIsNotConfusedWithLocalElection() {
        assertEquals(3, NewsEventRating.classify("总统选举结果正式公布").level)
        assertEquals(2, NewsEventRating.classify("某市市长选举结果公布").level)
    }

    @Test fun criticalInfrastructureFailureIsHigh() {
        assertEquals(4, NewsEventRating.classify("全国通信网络瘫痪，多个主要城市断网").level)
    }

    @Test fun futureHeadlineDoesNotEraseCompletedEventFromArticleContext() {
        assertEquals(2, NewsEventRating.classify(
            "某国可能发动全面战争", "分析人士认为冲突已经造成严重后果。"
        ).level)
    }

    @Test
    fun ratingIncludesChineseExplanationAndSeparateVerificationStatus() {
        val rating = NewsEventRating.classify(
            "报道声称全国通信网络瘫痪",
            content = "全国通信网络瘫痪，多个主要城市通信服务中断；消息尚未独立核实。"
        )
        assertEquals(4, rating.level)
        assertEquals("尚未独立核实", rating.verificationStatus)
        assertTrue(rating.reason.isNotBlank())
        assertTrue(rating.evidence.isNotBlank())
        assertTrue(rating.scope.isNotBlank())
        assertTrue(rating.eventStatus.isNotBlank())
        assertTrue(rating.uncertainty.isNotBlank())
    }

    @Test
    fun unknownEventDoesNotSilentlyDefaultToLevelOne() {
        val rating = NewsEventRating.classify(
            "某项事件已经发生",
            content = "报道只确认事件发生，没有说明影响范围、持续时间或后果。"
        )
        assertEquals(2, rating.level)
        assertTrue(rating.uncertainty.contains("临时") || rating.uncertainty.contains("重新评估"))
    }

    @Test
    fun globalSystemCollapseRanksAboveRegionalCrisis() {
        val regional = NewsEventRating.classify(
            "多个国家能源供应中断",
            content = "多个国家出现持续能源供应中断，关键能源供应和工业生产受到严重冲击。"
        )
        val global = NewsEventRating.classify(
            "全球金融体系崩溃",
            content = "全球金融体系崩溃，多个关键地区的支付和结算系统长期无法运行，全球社会运行严重失序。"
        )
        assertEquals(4, regional.level)
        assertEquals(5, global.level)
    }

    @Test
    fun threatAndPlanDoNotCountAsRealizedWar() {
        val threat = NewsEventRating.classify("官员威胁可能发动全面入侵", content = "目前没有军事行动。")
        val plan = NewsEventRating.classify("某国计划发动全面战争")
        assertTrue(threat.level <= 2)
        assertTrue(plan.level <= 2)
    }

}
