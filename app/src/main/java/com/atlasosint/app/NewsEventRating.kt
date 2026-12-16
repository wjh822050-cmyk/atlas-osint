package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Estimates the real-world significance of the event actually reported.
 *
 * This is a deterministic offline classifier, not an intelligence analyst. It
 * uses separate event-severity and demonstrated-scale signals so that a topic
 * word alone cannot make an ordinary report critical. Missing evidence is not
 * treated as proof of high impact.
 */
internal data class NewsEventRating(
    val level: Int,
    val label: String
) {
    companion object {
        fun classify(title: String, summary: String = "", content: String = ""): NewsEventRating {
            val headline = normalize(title)
            if (headline.isBlank()) return rating(1)

            val evidence = normalize(listOf(title, summary, content).joinToString(" "))
            // A threat or proposal is not the same as a completed event, but its
            // stated potential consequences still deserve an impact grade.
            val futureThreat = FUTURE_EVENT_PATTERNS.any { it.containsMatchIn(headline) }

            val deaths = extractMaximumCount(evidence, DEATH_PATTERNS)
            val injured = extractMaximumCount(evidence, INJURY_PATTERNS)
            val casualtyImpact = when {
                deaths >= 1_000 || injured >= 1_000 -> 10
                deaths >= 100 -> 8
                deaths >= 10 || injured >= 100 -> 6
                deaths >= 1 || injured >= 10 -> 3
                injured > 0 -> 1
                else -> 0
            }.takeIf { INCIDENT_TERMS.any(evidence::contains) } ?: 0

            // Take the strongest supported event family rather than adding every
            // overlapping keyword. This prevents keyword density from inflating a score.
            val eventImpact = listOf(
                score(evidence, CATASTROPHIC_EVENTS, 10),
                score(evidence, NATIONAL_CRISIS_EVENTS, 8),
                score(evidence, MAJOR_CONFLICT_EVENTS, 8),
                score(evidence, SEVERE_ECONOMIC_EVENTS, 8),
                score(evidence, MAJOR_DISASTER_EVENTS, 5),
                score(evidence, MAJOR_INFRASTRUCTURE_EVENTS, 5),
                score(evidence, MAJOR_CYBER_EVENTS, 5),
                score(evidence, MAJOR_HEALTH_EVENTS, 5),
                score(evidence, NATIONAL_POLITICAL_OUTCOMES, 4),
                score(evidence, NATIONAL_POLITICAL_DECISIONS, 4),
                score(evidence, MAJOR_NATIONAL_GOVERNANCE_EVENTS, 4),
                score(evidence, INTERNATIONAL_DECISIONS, 4),
                score(evidence, STRATEGIC_INTERNATIONAL_EVENTS, 5),
                score(evidence, NATIONAL_ECONOMIC_DECISIONS, 4),
                score(evidence, STRATEGIC_ECONOMIC_EVENTS, 5),
                score(evidence, CROSS_BORDER_MILITARY_ACTIONS, 5),
                score(evidence, REGIONAL_CONFLICT_EVENTS, 5),
                score(evidence, OTHER_MATERIAL_EVENTS, 3),
                score(evidence, MAJOR_NATIONAL_POLICY_ACTIONS, 4),
                score(evidence, MAJOR_POLITICAL_CRISIS, 5),
                score(evidence, MAJOR_CONFLICT_ACTIONS, 5),
                score(evidence, LARGE_SCALE_PUBLIC_UNREST, 5),
                score(evidence, MAJOR_INTERNATIONAL_ACTIONS, 4)
            ).maxOrNull() ?: 0

            // Explicit threats/plans are graded for potential impact, not treated as completed events.
            val futureThreatImpact = if (futureThreat) 4 else 0

            val scaleImpact = when {
                WIDESPREAD_CRITICAL_DISRUPTION.any(evidence::contains) -> 4
                WIDESPREAD_DISRUPTION.any(evidence::contains) -> 3
                CROSS_BORDER_SCOPE.any(evidence::contains) -> 2
                NATIONAL_SCOPE.any(evidence::contains) -> 2
                else -> 0
            }

            val impact = maxOf(
                eventImpact + if (eventImpact >= 8) 0 else scaleImpact,
                casualtyImpact,
                futureThreatImpact + if (futureThreatImpact >= 8) 0 else scaleImpact
            )
            return when {
                impact >= 10 -> rating(5)
                impact >= 7 -> rating(4)
                impact >= 4 -> rating(3)
                NON_CURRENT_AFFAIRS_TERMS.any(headline::contains) -> rating(1)
                else -> rating(2)
            }
        }

        /** Converts the deterministic local grade to the archive's existing rating contract. */
        fun toStoredResult(title: String, summary: String = "", content: String = ""): QwenNewsRater.Result {
            val grade = classify(title, summary, content)
            val rationale = when (grade.level) {
                5 -> "本地规则识别到灾难性事件、极大规模伤亡或系统性冲击信号。"
                4 -> "本地规则识别到重大冲突、国家级危机或广泛影响事件。"
                3 -> "本地规则识别到具有较大公共影响的重要事件或决策。"
                2 -> "目前未发现足以支持更高等级的重大影响证据。"
                else -> "本地规则判断该内容的公共事务影响较低。"
            }
            return QwenNewsRater.Result(
                level = grade.level,
                label = grade.label,
                summary = title.take(120),
                rationale = rationale,
                facts = listOf(title, summary).filter { it.isNotBlank() }.joinToString(" ").take(400),
                inferences = "根据事件性质、实际行动、影响范围及报道中的量化信息进行规则判断。",
                uncertainties = "未独立核验报道真实性；规则未覆盖的特殊语境可能影响评级。",
                confidence = 0.0,
                usedFallback = true
            )
        }

        private fun score(text: String, phrases: List<String>, value: Int): Int =
            if (phrases.any(text::contains)) value else 0

        private fun extractMaximumCount(text: String, patterns: List<Regex>): Int =
            patterns.flatMap { pattern ->
                pattern.findAll(text).mapNotNull { match ->
                    match.groupValues.getOrNull(1)
                        ?.replace(",", "")
                        ?.replace("，", "")
                        ?.toIntOrNull()
                }.toList()
            }.maxOrNull() ?: 0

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
            Regex("""(?:逾|超过|近)?\s*(\d[\d,，]*)\s*(?:人)?\s*(?:受伤|伤|injured|wounded)"""),
            Regex("""(?:受伤人数|伤者)(?:增至|达到|为|超过|逾)?\s*(\d[\d,，]*)""")
        )
        private val INCIDENT_TERMS = listOf(
            "爆炸", "爆燃", "枪击", "袭击", "事故", "火灾", "地震", "洪水",
            "坠机", "空难", "车祸", "列车脱轨", "踩踏", "冲突", "explosion",
            "shooting", "attack", "crash", "earthquake", "flood", "fire",
            "massacre", "casualties", "disaster"
        )
        private val FUTURE_EVENT_PATTERNS = listOf(
            Regex("""(?:可能|或将|计划|拟|考虑|准备|威胁|扬言|警告称).{0,18}(?:发动|实施|发起|袭击|入侵|攻击|开战|全面战争|军事行动)"""),
            Regex("""(?:发动|实施|发起|袭击|入侵|攻击|开战).{0,10}(?:计划|拟|可能|或将)"""),
            Regex("""(?:plans? to|threatens? to|may launch|might launch|could launch|proposes? to).{0,45}(?:attack|invade|strike|war|military operation)"""),
            Regex("""(?:attack|invasion|strike|war).{0,30}(?:planned|proposed|threatened|may happen)""")
        )

        private val CATASTROPHIC_EVENTS = listOf(
            "核战争爆发", "核打击发生", "核爆炸", "世界大战爆发",
            "金融体系崩溃", "financial system collapses",
            "全球金融体系崩溃", "全球经济体系崩溃",
            "nuclear war begins", "nuclear detonation", "world war breaks out",
            "global financial system collapse"
        )
        private val NATIONAL_CRISIS_EVENTS = listOf(
            "政变成功", "军方夺取政权", "政府垮台", "国家元首被推翻",
            "国家解体", "国家崩溃", "全国进入紧急状态", "全国性金融危机",
            "主权债务违约", "successful coup", "government collapses",
            "national emergency declared", "sovereign default", "state collapse"
        )
        private val MAJOR_CONFLICT_EVENTS = listOf(
            "全面战争爆发", "大规模武装冲突爆发", "全面入侵", "发动全面战争",
            "跨境军事入侵", "入侵邻国", "full-scale war begins",
            "large-scale armed conflict", "full-scale invasion",
            "launches a full-scale war"
        )
        private val SEVERE_ECONOMIC_EVENTS = listOf(
            "金融体系崩溃", "货币崩溃", "恶性通货膨胀", "全国经济崩溃",
            "银行体系崩溃", "financial system collapses", "currency collapse",
            "hyperinflation", "economic collapse", "banking system collapse"
        )
        private val MAJOR_DISASTER_EVENTS = listOf(
            "特大地震", "强烈地震", "大型核事故", "重大核泄漏",
            "毁灭性飓风", "特大洪灾", "大规模山火", "重大工业爆炸",
            "major earthquake", "nuclear disaster", "catastrophic hurricane",
            "devastating flood", "major industrial explosion"
        )
        private val MAJOR_INFRASTRUCTURE_EVENTS = listOf(
            "全国电网瘫痪", "多个主要城市电网瘫痪", "全国通信网络瘫痪", "全国通信中断", "全国互联网中断",
            "关键基础设施瘫痪", "金融系统瘫痪", "全国交通系统瘫痪",
            "national grid collapse", "nationwide internet outage",
            "critical infrastructure failure", "financial system disruption"
        )
        private val MAJOR_CYBER_EVENTS = listOf(
            "大规模网络攻击瘫痪", "国家级网络攻击", "全国性网络攻击",
            "关键基础设施遭网络攻击", "国家电网遭网络攻击",
            "nationwide cyberattack", "state-wide cyberattack",
            "cyberattack cripples critical infrastructure"
        )
        private val MAJOR_HEALTH_EVENTS = listOf(
            "新型病毒全球大流行", "全球性大流行", "全国公共卫生紧急状态",
            "国际公共卫生紧急事件", "跨国疫情暴发",
            "global pandemic", "public health emergency of international concern",
            "nationwide public health emergency"
        )
        private val NATIONAL_POLITICAL_OUTCOMES = listOf(
            "全国大选结果", "总统选举结果", "议会选举结果", "国会选举结果",
            "全国选举结果", "总统辞职", "总理辞职", "总统被罢免",
            "总理被罢免", "政府正式垮台", "新政府正式组建",
            "national election results", "president resigns", "prime minister resigns",
            "government formally collapses"
        )
        private val INTERNATIONAL_DECISIONS = listOf(
            "签署和平协议", "两国签署停火协议", "双方签署停火协议",
            "两国政府签署停火协议", "双方政府签署停火协议", "签署停火协议",
            "多国签署条约", "联合国安理会通过制裁", "欧盟宣布对某国实施新制裁",
            "美国宣布对某国实施新制裁", "多国联合制裁",
            "peace agreement signed", "ceasefire agreement signed",
            "un security council sanctions", "multilateral sanctions imposed"
        )
        private val NATIONAL_POLITICAL_DECISIONS = listOf(
            "总统宣布内阁改组", "总理宣布内阁改组",
            "president announces cabinet reshuffle", "prime minister announces cabinet reshuffle"
        )
        // Broad event families capture common reporting variants, not only one exact headline.
        private val MAJOR_NATIONAL_GOVERNANCE_EVENTS = listOf(
            "解散国会", "解散议会", "议会宣布解散", "国会宣布解散", "提前举行全国大选", "提前举行总统选举",
            "宣布全国紧急状态", "全国进入紧急状态", "宣布戒严", "实施全国戒严",
            "通过新宪法", "宪法修正案通过", "全民公投决定国家地位",
            "国家宣布退出国际组织", "政府宣布重大政治改革",
            "parliament dissolved", "snap national election", "state of emergency declared",
            "martial law declared", "new constitution adopted", "constitutional referendum"
        )
        private val STRATEGIC_INTERNATIONAL_EVENTS = listOf(
            "多国实施全面制裁", "多国联合实施经济制裁", "联合国安理会通过强制制裁",
            "北约启动集体防御", "启动北约第五条", "建立国际军事联盟",
            "正式断绝外交关系", "宣布断绝外交关系", "断绝外交关系", "两国断交", "多个国家撤回外交承认",
            "签署具有约束力的国际条约", "国际法院作出具有约束力裁决",
            "全面禁运", "对关键能源出口实施禁运",
            "multilateral comprehensive sanctions", "nato invokes article 5",
            "collective defence activated", "countries sever diplomatic relations",
            "binding international treaty signed", "comprehensive trade embargo"
        )
        private val STRATEGIC_ECONOMIC_EVENTS = listOf(
            "宣布主权债务违约", "暂停偿还外债", "实施资本管制",
            "货币大幅贬值", "本币暴跌", "银行挤兑蔓延", "主要银行倒闭",
            "全国性银行危机", "全国性经济衰退", "政府实施紧急金融救助",
            "sovereign debt default", "capital controls imposed",
            "currency plunges", "major banks collapse", "nationwide banking crisis",
            "emergency financial bailout"
        )
        private val REGIONAL_CONFLICT_EVENTS = listOf(
            "地区战争爆发", "地区冲突升级为战争", "多国卷入武装冲突",
            "冲突蔓延至多个国家", "多个国家发生交战", "大规模跨境军事行动",
            "区域性军事冲突", "多国军队直接交战",
            "regional war breaks out", "regional conflict escalates into war",
            "multiple countries enter the conflict", "war spreads across borders"
        )
        private val NATIONAL_ECONOMIC_DECISIONS = listOf(
            "央行宣布下调基准利率", "央行宣布上调基准利率",
            "中央银行下调基准利率", "中央银行上调基准利率",
            "政府公布国家财政预算案", "政府公布新一年度国家财政预算案",
            "国会通过重大经济法案", "全国性税制改革正式实施",
            "central bank cuts its benchmark rate",
            "central bank raises its benchmark rate",
            "national budget approved", "major tax reform takes effect"
        )
        private val CROSS_BORDER_MILITARY_ACTIONS = listOf(
            "跨境导弹袭击", "跨境军事打击", "对邻国发动空袭",
            "对邻国发动导弹袭击", "越境军事行动", "跨境武装袭击",
            "cross-border missile strike", "cross-border military strike",
            "airstrike on a neighboring country", "cross-border armed attack"
        )
        private val OTHER_MATERIAL_EVENTS = listOf(
            "全国性罢工开始",
            "全国范围大规模抗议", "重要国际条约正式生效",
            "major nationwide strike", "large-scale nationwide protests",
            "major international treaty takes effect"
        )

        // National-level actions are material even when an article has no casualty count.
        private val MAJOR_NATIONAL_POLICY_ACTIONS = listOf(
            "总统签署行政命令", "签署行政命令", "行政命令正式生效", "国会通过重大法案",
            "议会通过重大法案", "通过新法", "新法正式生效", "颁布新法律",
            "实施全国性政策", "全国性政策正式实施", "全面加征关税", "对进口商品加征关税",
            "实施全国性禁令", "全国范围实施禁令", "政府正式实施重大改革",
            "executive order signed", "major national law passed", "new law takes effect",
            "nationwide policy takes effect", "broad tariffs imposed", "nationwide ban takes effect"
        )
        private val MAJOR_POLITICAL_CRISIS = listOf(
            "总统遭弹劾", "总统被弹劾", "总统被罢免", "总统被判刑", "总统被起诉",
            "总理遭弹劾", "政府信任案未通过", "联合政府垮台", "执政联盟解体",
            "宪法法院裁定", "最高法院作出重大裁决", "最高法院推翻",
            "president impeached", "president removed from office", "government loses confidence vote",
            "coalition government collapses", "constitutional court rules", "supreme court overturns"
        )
        private val MAJOR_CONFLICT_ACTIONS = listOf(
            "发动大规模空袭", "发动空袭", "发射导弹袭击", "发动导弹袭击", "地面部队入侵",
            "军队越境进攻", "占领邻国领土", "对邻国发动军事打击", "对另一国发动袭击",
            "launches airstrikes", "launches missile strikes", "ground forces invade",
            "cross-border offensive", "military strikes against another country"
        )
        private val LARGE_SCALE_PUBLIC_UNREST = listOf(
            "全国性大规模抗议", "全国范围大规模示威", "大规模反政府抗议",
            "数十万人参加抗议", "全国多地爆发抗议", "多地爆发大规模示威",
            "nationwide mass protests", "large-scale anti-government protests",
            "mass demonstrations across the country"
        )
        private val MAJOR_INTERNATIONAL_ACTIONS = listOf(
            "多国联合实施制裁", "多国实施全面制裁", "对该国实施全面经济制裁",
            "宣布全面贸易禁运", "全面贸易禁运生效", "关键能源出口禁运",
            "正式建立军事联盟", "启动集体防御机制", "国际条约正式生效",
            "multilateral sanctions take effect", "comprehensive trade embargo",
            "collective defence mechanism activated", "international treaty enters into force"
        )

        private val WIDESPREAD_CRITICAL_DISRUPTION = listOf(
            "全国大范围停电", "多个主要城市电网瘫痪", "全国通信网络瘫痪", "全国通信中断",
            "全国互联网中断", "全国金融系统瘫痪", "多个国家电网瘫痪",
            "nationwide blackout", "multiple national grids fail",
            "nationwide communications outage"
        )
        private val WIDESPREAD_DISRUPTION = listOf(
            "大范围停电", "大面积断电", "全国网络中断", "全国交通中断",
            "大规模撤离", "大范围疏散", "供应链中断",
            "widespread outage", "mass evacuation", "supply chain disruption"
        )
        private val CROSS_BORDER_SCOPE = listOf(
            "跨境", "邻国", "对邻国", "两国", "多国", "多个国家", "国际范围", "地区性冲突",
            "cross-border", "neighboring country", "multinational", "between two countries", "北约", "集体防御", "国际联盟"
        )
        private val NATIONAL_SCOPE = listOf(
            "全国", "全国范围", "全国性", "全国各地", "全国实施", "全国范围内",
            "全国生效", "全境", "全行业", "国家级", "该国", "本国", "国内", "多省",
            "多个主要城市", "多个州", "nationwide"
        )
        private val NON_CURRENT_AFFAIRS_TERMS = listOf(
            "新款手机", "新款智能手机", "新品发布", "电影上映", "电视剧开播",
            "明星恋情", "演唱会", "球赛结果", "冠军诞生", "时尚周", "食谱",
            "new smartphone", "product launch", "movie release", "celebrity",
            "concert", "match result", "fashion week", "recipe"
        )
    }
}
