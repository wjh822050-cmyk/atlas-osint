package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Rates the real-world impact described in a news headline and feed summary.
 *
 * This is a conservative local heuristic. It does not infer that a threatened,
 * proposed, or planned action has already happened, and it does not measure
 * intelligence value. Uses the full article text when the feed provides it; title and summary remain the fallback. Every non-empty report receives a level, while the level remains an estimate when source details are incomplete.
 */
internal data class NewsEventRating(
    val level: Int,
    val label: String
) {
    companion object {
        fun classify(title: String, summary: String = "", content: String = ""): NewsEventRating {
            val headline = normalize(title)
            val evidence = normalize("$title $summary $content")
            if (headline.isBlank()) return rating(1)

            val incident = INCIDENT_TERMS.any(evidence::contains)
            val deaths = if (incident) extractMaximumCount(evidence, DEATH_PATTERNS) else 0
            val injured = if (incident) extractMaximumCount(evidence, INJURY_PATTERNS) else 0

            // A headline-level future framing is not evidence that the event occurred.
            if (FUTURE_EVENT_PATTERNS.any { it.containsMatchIn(headline) }) return rating(2)

            // Score independent consequences rather than assigning a level because
            // one broad topic word appears. The same topic can therefore land at
            // different levels when its scale and real-world consequences differ.
            var impact = 0

            impact += when {
                deaths >= 1_000 || injured >= 1_000 -> 10
                deaths >= 100 || injured >= 1_000 -> 7
                deaths >= 10 || injured >= 100 -> 5
                deaths >= 1 || injured >= 10 -> 2
                else -> 0
            }

            if (CATASTROPHIC_EVENTS.any(evidence::contains)) impact += 10
            if (NATIONAL_CRISIS_EVENTS.any(evidence::contains)) impact += 7
            if (MAJOR_CONFLICT_EVENTS.any(evidence::contains)) impact += 6
            if (SEVERE_ECONOMIC_EVENTS.any(evidence::contains)) impact += 6

            // Material national decisions and international outcomes matter, but
            // a generic mention of an institution or topic is not enough by itself.
            if (NATIONAL_OUTCOME_EVENTS.any(evidence::contains)) impact += 3
            if (NATIONAL_INSTITUTION_EVENTS.any(evidence::contains)) impact += 3
            if (MAJOR_POLICY_EVENTS.any(evidence::contains)) impact += 3
            if (SANCTIONS_DECISION_EVENTS.any(evidence::contains)) impact += 3
            if (INTERNATIONAL_AGREEMENT_EVENTS.any(evidence::contains)) impact += 3
            if (SIGNIFICANT_CURRENT_AFFAIRS_EVENTS.any(evidence::contains)) impact += 1

            // Scope and operational consequences add weight only when supported
            // by concrete wording in the report.
            if (NATIONAL_SCOPE_TERMS.any(evidence::contains)) impact += 1
            if (CROSS_BORDER_SCOPE_TERMS.any(evidence::contains)) impact += 1
            if (CROSS_BORDER_ATTACK_EVENTS.any(evidence::contains)) impact += 2
            if (WIDESPREAD_DISRUPTION_TERMS.any(evidence::contains)) impact += 3
            if (CRITICAL_SYSTEM_IMPACT_TERMS.any(evidence::contains)) impact += 2

            // Local routine actions remain low unless separate evidence establishes
            // substantial casualties, national consequences, or wider disruption.
            if (impact >= 10) return rating(5)
            if (impact >= 6) return rating(4)
            if (impact >= 3) return rating(3)

            if (LOCAL_EVENT_TERMS.any(evidence::contains) ||
                LIMITED_ACTION_TERMS.any(evidence::contains)
            ) return rating(2)

            if (NON_CURRENT_AFFAIRS_TERMS.any(headline::contains)) return rating(1)

            return rating(2)
        }

        private fun extractMaximumCount(text: String, patterns: List<Regex>): Int =
            patterns.maxOfOrNull { pattern ->
                pattern.findAll(text).mapNotNull { match ->
                    match.groupValues.getOrNull(1)
                        ?.replace(",", "")
                        ?.replace("，", "")
                        ?.toIntOrNull()
                }.maxOrNull() ?: 0
            } ?: 0

        private fun normalize(value: String): String =
            Normalizer.normalize(value, Normalizer.Form.NFKC)
                .lowercase(Locale.ROOT)
                .replace(Regex("""[\t\r\n]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()

        private fun rating(level: Int) = NewsEventRating(
            level = level,
            label = when (level) {
                5 -> "极高"
                4 -> "高"
                3 -> "中等"
                2 -> "低"
                else -> "极低"
            }
        )

        private val DEATH_PATTERNS = listOf(
            Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:死亡|死|遇难|丧生|killed|dead)"""),
            Regex("""(?:死亡人数|遇难人数)(?:增至|达到|为|升至)?\s*(\d[\d,，]*)""")
        )
        private val INJURY_PATTERNS = listOf(
            Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:受伤|伤|injured|wounded)"""),
            Regex("""(?:受伤人数|伤者)(?:增至|达到|为|超过|逾)?\s*(\d[\d,，]*)""")
        )
        private val INCIDENT_TERMS = listOf(
            "爆炸", "爆燃", "枪击", "袭击", "事故", "火灾", "地震", "洪水",
            "坠机", "空难", "车祸", "列车脱轨", "踩踏", "冲突",
            "explosion", "shooting", "attack", "crash", "earthquake", "flood",
            "fire", "massacre", "casualties"
        )
        private val FUTURE_EVENT_PATTERNS = listOf(
            Regex("""(?:可能|或将|计划|拟|考虑|准备|威胁|扬言|警告称).{0,18}(?:发动|实施|发起|袭击|入侵|攻击|开战|全面战争|军事行动)"""),
            Regex("""(?:发动|实施|发起|袭击|入侵|攻击|开战).{0,10}(?:计划|拟|可能|或将)"""),
            Regex("""(?:plans? to|threatens? to|may launch|might launch|could launch|proposes? to).{0,45}(?:attack|invade|strike|war|military operation)"""),
            Regex("""(?:attack|invasion|strike|war).{0,30}(?:planned|proposed|threatened|may happen)""")
        )
        private val CATASTROPHIC_EVENTS = listOf(
            "核战争爆发", "核打击发生", "核爆炸", "世界大战爆发",
            "国家崩溃", "国家解体", "全球金融体系崩溃",
            "nuclear war begins", "nuclear detonation", "world war breaks out",
            "state collapse", "global financial system collapse"
        )
        private val NATIONAL_CRISIS_EVENTS = listOf(
            "政变成功", "军方夺取政权", "政府垮台", "国家元首被推翻",
            "全国进入紧急状态", "全国性金融危机", "主权债务违约",
            "成功政变", "government collapses", "successful coup",
            "national emergency declared", "sovereign default",
            "nationwide financial crisis"
        )
        private val MAJOR_CONFLICT_EVENTS = listOf(
            "全面战争爆发", "大规模武装冲突爆发", "全面入侵", "发动全面战争",
            "跨境军事入侵", "full-scale war begins", "large-scale armed conflict",
            "full-scale invasion", "launches a full-scale war"
        )
        private val SEVERE_ECONOMIC_EVENTS = listOf(
            "金融体系崩溃", "货币崩溃", "恶性通货膨胀", "全国经济崩溃",
            "financial system collapses", "currency collapse", "hyperinflation",
            "economic collapse"
        )
        private val NATIONAL_OUTCOME_EVENTS = listOf(
            "全国大选结果", "总统选举结果", "议会选举结果", "国会选举结果",
            "全国选举结果", "national election results", "parliamentary election results"
        )
        private val MAJOR_POLICY_EVENTS = listOf(
            "正式实施全国性政策", "全国性政策生效", "央行宣布下调基准利率",
            "央行宣布上调基准利率", "中央银行下调基准利率",
            "中央银行上调基准利率", "国会通过法案", "议会通过法案",
            "政府正式实施", "政策正式生效", "central bank cuts its benchmark rate",
            "central bank raises its benchmark rate", "parliament passes the bill",
            "government implements the policy", "国家财政预算案", "全国财政预算", "国家预算案"
        )
        private val SANCTIONS_DECISION_EVENTS = listOf(
            "实施新制裁", "实施制裁", "解除制裁",
            "sanctions imposed", "sanctions lifted"
        )
        private val INTERNATIONAL_AGREEMENT_EVENTS = listOf(
            "两国签署停火协议", "两国政府签署停火协议", "双方签署停火协议", "签署和平协议",
            "两国签署条约", "多国达成协议", "ceasefire agreement signed",
            "peace agreement signed", "treaty signed by"
        )
        private val SIGNIFICANT_CURRENT_AFFAIRS_EVENTS = listOf(
            // Government, elections, diplomacy and international institutions
            "总统辞职", "总理辞职", "总统就职", "总理就职", "内阁改组", "政府改组",
            "组建新政府", "解散议会", "提前大选", "提前举行大选", "宪法法院裁决",
            "最高法院裁决", "议会通过", "国会通过", "外交关系", "断绝外交关系",
            "召回大使", "驱逐外交官", "外交峰会", "领导人会晤", "国事访问",
            "国际制裁", "实施制裁", "实施新制裁", "宣布新制裁", "解除制裁", "制裁措施", "联合国安理会",
            "欧盟委员会", "北约峰会", "国际条约", "签署协议", "达成协议",
            "和平谈判", "停火谈判", "停火协议", "和平协议",
            // Security, military and strategic developments
            "军事行动", "发动空袭", "实施空袭", "导弹袭击", "无人机袭击",
            "跨境袭击", "边境冲突", "军事演习", "武器援助", "军事援助",
            "国防预算", "部队部署", "撤军",
            // National economy, finance, trade and energy
            "央行宣布", "中央银行宣布", "基准利率", "利率决议", "通货膨胀",
            "经济增长", "经济衰退", "财政预算", "预算案", "财政政策",
            "贸易协定", "贸易谈判", "提高关税", "降低关税", "加征关税",
            "能源供应", "石油供应", "天然气供应", "能源危机", "银行倒闭",
            "大型银行", "金融市场", "股市暴跌", "货币贬值", "主权债务",
            // Critical infrastructure, technology and public safety
            "大规模网络攻击", "大规模数据泄露", "关键基础设施",
            "电网瘫痪", "全国停电", "核电站", "核设施", "大型企业破产",
            "供应链中断", "港口关闭", "机场关闭", "主要铁路", "航运中断",
            "公共卫生紧急状态", "疫情暴发", "重大自然灾害", "大规模撤离",
            "全国罢工", "全国性抗议", "大规模示威",
            // Common English equivalents
            "president resigns", "prime minister resigns", "cabinet reshuffle",
            "snap election", "parliament dissolved", "supreme court ruling",
            "sanctions imposed", "sanctions lifted", "ambassador recalled",
            "diplomatic relations", "leaders summit", "ceasefire talks",
            "peace negotiations", "military operation", "airstrike", "missile strike",
            "cross-border attack", "troop deployment", "central bank announces",
            "interest rate decision", "inflation rate", "recession", "national budget",
            "trade agreement", "tariffs imposed", "energy crisis", "bank collapse",
            "mass cyberattack", "critical infrastructure", "nationwide blackout",
            "public health emergency", "national strike", "mass evacuation"
        )
        private val NATIONAL_INSTITUTION_EVENTS = listOf(
            "总统辞职", "总理辞职", "总统就职", "总理就职", "内阁改组",
            "政府改组", "组建新政府", "解散议会", "government resigns",
            "cabinet reshuffle", "government formed", "parliament dissolved"
        )
        private val NATIONAL_SCOPE_TERMS = listOf(
            "全国", "全国范围", "全国性", "全国各地", "全国实施", "全国生效", "国家级", "多省", "多个主要城市", "大范围",
            "全国经济", "全国政治", "全国安全", "nationally", "nationwide"
        )
        private val CROSS_BORDER_SCOPE_TERMS = listOf(
            "跨境", "两国", "多国", "多个国家", "国际范围", "地区性冲突",
            "cross-border", "multinational", "internationally"
        )
        private val CROSS_BORDER_ATTACK_EVENTS = listOf(
            "跨境导弹袭击", "跨境袭击", "跨境军事打击",
            "cross-border attack", "cross-border missile strike"
        )
        private val WIDESPREAD_DISRUPTION_TERMS = listOf(
            "全国停电", "大范围停电", "大面积断电", "全国网络中断",
            "全国交通中断", "大规模撤离", "大范围疏散", "供应链中断",
            "nationwide blackout", "widespread outage", "mass evacuation",
            "supply chain disruption"
        )
        private val CRITICAL_SYSTEM_IMPACT_TERMS = listOf(
            "关键基础设施瘫痪", "电网瘫痪", "核电站事故", "核设施受损",
            "主要港口关闭", "全国通信中断", "金融系统瘫痪",
            "critical infrastructure failure", "power grid failure",
            "nuclear plant accident", "major port closure", "financial system disruption"
        )
        private val LOCAL_EVENT_TERMS = listOf(
            "警方逮捕", "当地警方", "多人被捕", "被捕", "拘留", "示威", "抗议",
            "小型事故", "局部停电", "研究中心关闭", "撤销研究中心",
            "大学关闭研究中心", "police arrest", "detained", "local protest",
            "small accident", "localized power outage"
        )
        private val LIMITED_ACTION_TERMS = listOf(
            "扩大边境军事部署", "边境军事部署", "军事部署", "部队调动",
            "启动调查", "展开调查", "法院阻止", "法官阻止",
            "military deployment", "troop movement", "launches investigation",
            "court blocks", "judge blocks"
        )
        private val NON_CURRENT_AFFAIRS_TERMS = listOf(
            "新款手机", "新款智能手机", "新品发布", "电影上映", "电视剧开播",
            "明星恋情", "演唱会", "球赛结果", "冠军诞生", "时尚周", "食谱",
            "new smartphone", "product launch", "movie release", "celebrity",
            "concert", "match result", "fashion week", "recipe"
        )
    }
}
