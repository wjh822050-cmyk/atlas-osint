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

    @Test fun routineCentralBankRateChangeIsLimitedImpact() {
        assertEquals(2, NewsEventRating.classify("该国央行宣布下调基准利率").level)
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

    @Test fun humanLabeledRealNewsCalibrationSet() {
        data class Sample(val id: String, val title: String, val body: String, val expected: Int)
        val samples = listOf(
            Sample("RN-001", "台湾股市盘中短暂下跌逾千点后收敛",
                "单一交易日内台湾市场下跌约1047点、跌幅接近3%，随后跌势略为收敛；没有证据显示交易或支付系统停摆。", 1),
            Sample("RN-002", "英国能源行业小规模网络攻击影响有限",
                "英国政府确认能源行业一个小规模目标遭网络攻击，官方评估称影响有限，未威胁能源供应；没有出现大范围停电或服务中断。", 1),
            Sample("RN-003", "中国解除对德国半导体供应商的出口管制",
                "中国商务部将德国单一企业移出出口管制名单，解除其出口限制并恢复原料供应渠道；影响目前集中在该企业及其供应链。", 2),
            Sample("RN-004", "老挝正式退出联合国最不发达国家类别",
                "联合国确认老挝正式退出最不发达国家类别，改变一个国家的发展地位；后续仍需处理债务、气候脆弱性和贸易转型挑战。", 2),
            Sample("RN-005", "加拿大推出免费人工智能素养课程",
                "加拿大正式向公众开放免费人工智能素养课程，内容涵盖深度伪造和大语言模型基础；这是公共教育项目上线，没有证据显示造成全国性产业或关键系统影响。", 1),
            Sample("RN-006", "美联储年内第二次上调政策利率",
                "美联储将政策利率上调至4.00%至4.25%，这是2026年第二次加息，属于单一国家央行的政策调整，报道未显示多国金融系统出现危机。", 2),
            Sample("RN-007", "伦敦地铁罢工导致通勤和商户受扰",
                "伦敦地铁罢工期间通勤者大量留在家中，餐饮和零售商户客流及销售下滑，部分时段服务约为正常水平的85%，影响集中在伦敦城市交通和商业活动。", 2),
            Sample("RN-008", "意大利全国性总罢工影响交通学校和医疗服务",
                "意大利全国性总罢工造成公共交通、学校、医院和公共部门多个行业服务受扰，多个城市出现服务减少；未显示国家关键系统长期瘫痪。", 3),
            Sample("RN-009", "国际法院裁决缅甸在罗兴亚案中承担责任",
                "国际法院作出具有约束力的裁决，认定缅甸对罗兴亚群体承担国际法责任，并要求缅甸履行相关法律义务。", 3),
            Sample("RN-010", "霍尔木兹海峡航运受阻引发全球能源供应冲击",
                "国际能源署报告称霍尔木兹海峡航运受阻造成全球范围内能源供应冲击，油气价格升至纪录高位，多个国家和地区受到影响，形成全球能源贸易与供应的严重冲击。", 4),
            Sample("RN-011", "美国与越南计划在G20期间签署贸易协议",
                "美国与越南计划在G20领导人峰会期间签署贸易协议，拟降低部分关税并扩大采购；报道发布时协议尚未签署，实际影响尚未发生。", 1),
            Sample("RN-012", "美国与印度签署贸易协议但关键条款未公布",
                "美国和印度签署贸易协议，但关键条款尚未公布，实际执行和贸易影响尚未发生。", 2),
            Sample("RN-013", "欧盟发布反外国信息操弄蓝图",
                "欧盟发布反外国信息操弄蓝图，旨在加强成员国应对能力；具体措施仍待落实，实际影响尚未发生。", 2),
            Sample("RN-014", "韩国计划将刑事责任年龄下调至13岁",
                "韩国政府计划将刑事责任年龄从14岁下调至13岁，修法尚未通过，改革尚未正式执行。", 2),
            Sample("RN-015", "欧洲央行预计本周再次加息",
                "市场预计欧洲央行将在12月17日会议上上调基准利率，决策尚未公布，实际利率调整尚未发生。", 1),
            Sample("RN-016", "朝鲜计划调整核发展目标并警告日本",
                "朝鲜官员称计划修订核发展目标并将日本称为重要目标；报道没有确认新的军事行动，也没有实际破坏，目前只有公开表态和威胁。", 2),
            Sample("RN-017", "菲律宾副总统弹劾案即将表决",
                "菲律宾副总统弹劾案表决即将举行，投票尚未进行，尚无权力变化，也没有正式裁决。", 2)
        )
        samples.forEach { sample ->
            val actual = NewsEventRating.classify(sample.title, sample.body).level
            assertEquals(sample.id + ": expected " + sample.expected + ", got " + actual,
                sample.expected, actual)
        }
    }

    @Test fun broadNationalAndInternationalDecisionsAreNotDefaultedToLow() {
        assertEquals(3, NewsEventRating.classify("议会通过全国性司法改革法案").level)
        assertEquals(3, NewsEventRating.classify("政府正式实施全国性能源政策改革").level)
        assertEquals(3, NewsEventRating.classify("国际法院作出具有约束力的最终裁决").level)
        assertEquals(3, NewsEventRating.classify("多个国家正式签署重要国际条约").level)
        assertEquals(3, NewsEventRating.classify("全国范围实施大规模公共交通停运措施").level)
    }

    @Test fun globalSystemicImpactCanReachLevelFiveWithoutNuclearWarKeyword() {
        assertEquals(5, NewsEventRating.classify("全球金融体系发生系统性崩溃").level)
        assertEquals(5, NewsEventRating.classify("全球互联网基础设施全面瘫痪").level)
    }

    @Test fun unrelatedRoutineMentionInBodyDoesNotDowngradeTheReportedEvent() {
        assertEquals(2, NewsEventRating.classify(
            "地方公共政策调整方案公布",
            "另一则消息提到某公司发布新款智能手机。" 
        ).level)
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
