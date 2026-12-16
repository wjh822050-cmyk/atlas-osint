package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

data class ArticleImpactRating(
    val level: Int,
    val label: String,
    val rationale: String,
    val evidence: String,
    val engineVersion: Int = NewsEventRating.ENGINE_VERSION
)

/**
 * Deterministic, offline assessment of the real-world impact described by a report.
 * It evaluates event type, realized action, scale, duration/disruption and consequences.
 * It does not use a model, network service, publisher identity or political viewpoint.
 */
object NewsEventRating {
    const val ENGINE_VERSION = 3

    private data class Rule(val level: Int, val description: String, val patterns: List<Regex>)

    private val rules = listOf(
        Rule(5, "全球性或系统性灾难", listOf(
            Regex("""核战争(?:爆发|开始|发生)?"""),
            Regex("""世界大战(?:爆发|开始)?"""),
            Regex("""全球(?:性)?大流行(?:病)?"""),
            Regex("""全球金融体系(?:发生|出现|遭遇)?(?:系统性)?(?:崩溃|瓦解)"""),
            Regex("""全球经济体系(?:发生|出现|遭遇)?(?:系统性)?(?:崩溃|瓦解)"""),
            Regex("""全球互联网(?:基础设施)?(?:发生|出现)?(?:全面)?(?:瘫痪|中断)"""),
            Regex("""全球关键基础设施(?:瘫痪|失效)""")
        )),
        Rule(4, "国家级危机、重大冲突或关键系统严重失灵", listOf(
            Regex("""全面战争(?:爆发|开始)?"""),
            Regex("""大规模武装冲突(?:爆发)?"""),
            Regex("""(?:全面|大规模|跨境|境外)军事(?:入侵|进攻|打击|行动)"""),
            Regex("""(?:俄罗斯|俄军|某国军队|军队).{0,12}入侵(?:乌克兰|邻国|他国)"""),
            Regex("""入侵(?:邻国|他国|乌克兰)"""),
            Regex("""政变成功|军方(?:夺权|接管政权)|政府(?:垮台|倒台)"""),
            Regex("""国家(?:解体|崩溃)|国家元首被推翻"""),
            Regex("""全国(?:范围)?紧急状态|全国(?:范围)?戒严"""),
            Regex("""全国(?:电网|通信网络|互联网|交通系统)(?:瘫痪|崩溃|全面中断)"""),
            Regex("""(?:全国|多个主要城市|多个省份).{0,10}(?:电网|供电系统)(?:瘫痪|崩溃|大范围停电)"""),
            Regex("""跨境.{0,8}(?:导弹)?袭击|发动跨境(?:导弹)?袭击"""),
            Regex("""关键基础设施(?:全面)?瘫痪|国家级关键基础设施失灵"""),
            Regex("""全国性(?:银行|金融)危机|银行体系崩溃|主权债务违约"""),
            Regex("""实施全国性资本管制|全国实施资本管制|(?:国家|政府|该国).{0,8}实施资本管制"""),
            Regex("""多国(?:直接)?卷入战争|多国卷入武装冲突|多国军队直接交战|战争蔓延至多个国家|地区战争爆发"""),
            Regex("""国际公共卫生紧急事件|全国公共卫生紧急状态"""),
            Regex("""全国性大规模暴力冲突|全国范围大规模骚乱"""),
            Regex("""种族灭绝|大规模屠杀|大屠杀|反人类罪行"""),
            Regex("""majority of the national grid fails|nationwide banking crisis|sovereign debt default"""),
            Regex("""full.scale invasion|full.scale war|government collapses|successful coup"""),
            Regex("""genocide|crimes against humanity|global internet outage"""),
            Regex("""全球(?:范围内)?能源(?:供应|贸易)(?:遭受|受到|出现)?(?:严重)?冲击"""),
            Regex("""全球能源供应(?:中断|危机|短缺)"""),
            Regex("""(?:国家级|全国).{0,12}(?:能源系统|电力系统|供水系统|铁路系统|金融系统)(?:瘫痪|崩溃|全面中断)""")
        )),
        Rule(3, "具有全国性、跨地区或重要公共后果的事件", listOf(
            Regex("""(?:总统|总理|首相|政府).{0,12}(?:辞职|下台|改组内阁|解散政府)"""),
            Regex("""(?:全国|总统|国会|议会).{0,12}(?:大选|选举)结果(?:公布|出炉|揭晓)?"""),
            Regex("""(?:国会|议会)宣布解散|解散(?:国会|议会)|提前举行全国大选"""),
            Regex("""通过新宪法|宪法修正案通过|宪法法院作出重大裁决"""),
            Regex("""全国性(?:重大)?法律(?:通过|生效)|国家级政策(?:出台|实施)"""),
            Regex("""政府公布(?:新)?国家预算|国家财政预算案(?:获批|通过|公布)"""),
            Regex("""(?:签署|达成)(?:和平协议|停火协议)|正式签署停火协议"""),
            Regex("""(?:联合国安理会|欧盟|美国).{0,30}(?:通过|宣布|实施).{0,8}(?:制裁|禁运)"""),
            Regex("""多国(?:联合)?实施(?:经济)?制裁|多国签署国际条约"""),
            Regex("""最高法院(?:裁定|判决|推翻)|国际法院作出(?:最终|重大)?裁决"""),
            Regex("""全国性大规模抗议|多个省份爆发大规模抗议|多地爆发大规模示威"""),
            Regex("""全国性罢工|多个行业联合罢工|全国范围交通瘫痪"""),
            Regex("""多个省份(?:遭受|发生)严重(?:洪灾|地震|山火|灾害)"""),
            Regex("""大规模数据泄露|数百万用户数据泄露|国家级网络攻击"""),
            Regex("""重大科技突破(?:改变|影响)关键产业|关键技术出口全面受限"""),
            Regex("""national election results|parliament dissolved|constitutional court rules"""),
            Regex("""ceasefire agreement signed|peace agreement signed|nationwide protests"""),
            Regex("""central bank raises rates|central bank cuts rates|major data breach"""),
            Regex("""(?:全国|国家层面|国家级|全国范围).{0,18}(?:实施|宣布|通过|发生|爆发|关闭|中断|停运|停产|停课|停学|疏散|撤离|抗议|罢工|污染|疫情|禁令|改革|裁决|封锁)"""),
            Regex("""(?:多个省份|多地|多个城市|多个主要城市).{0,18}(?:爆发|发生|遭受|停运|中断|受灾|疏散|撤离|抗议|罢工|污染|停产|关闭)"""),
            Regex("""(?:重大|严重|大规模).{0,12}(?:环境污染|石油泄漏|生态破坏|网络攻击|数据泄露|疫情暴发|公共卫生事件|交通中断|能源短缺)"""),
            Regex("""(?:跨国|跨境|多国|国际).{0,18}(?:行动|协议|冲突|制裁|禁运|攻击|事故|疫情|合作|谈判|诉讼|裁决|中断|封锁)"""),
            // Material national decisions across policy, law, governance and public services.
            Regex("""(?:政府|总统|总理|首相|议会|国会|最高法院|宪法法院).{0,20}(?:正式|宣布|决定|批准|通过|签署|实施|废除|撤销|解除|下令|裁定|判决).{0,20}(?:全国性|国家级|重大|关键|紧急|法律|政策|改革|禁令|条约|预算|权力|司法|安全|经济|能源|移民|税收|贸易|外交|宪法)"""),
            Regex("""(?:全国性|国家级|全国范围).{0,18}(?:法律生效|法案通过|宪法修正|政策实施|重大改革|紧急措施|公共服务中断|学校停课|医疗服务中断|交通停运)"""),
            Regex("""(?:国家|政府|总统|总理|议会|国会).{0,18}(?:宣布|决定|正式).{0,12}(?:退出|加入|承认|断绝外交关系|召回大使|关闭边境|实施禁令|实施制裁|启动改革)"""),
            Regex("""(?:多个国家|多国|国际组织|联合国|欧盟).{0,20}(?:正式签署|达成协议|通过决议|启动行动|实施制裁|宣布禁运|建立机制|作出裁决)"""),
            Regex("""(?:全国|全国范围|多个地区|多个省份).{0,18}(?:大规模撤离|大规模疏散|实施宵禁|实施戒严|全面罢工|大规模停课|公共交通停运|医疗系统受扰)"""),
            Regex("""(?:最高法院|国际法院|国际刑事法院|宪法法院).{0,24}(?:作出|发布|宣布|裁定|判决).{0,18}(?:具有约束力|最终|重大|违宪|承担责任|违法|暂停|撤销|推翻)"""),
            Regex("""(?:国家级|全国性|跨地区).{0,18}(?:金融改革|税制改革|司法改革|教育改革|医疗改革|社会保障改革|土地改革|能源政策|移民政策)""")
        )),
        Rule(2, "存在具体事件，但目前体现为局部或有限影响", listOf(
            Regex("""(?:当地|地方|单一城市|一个地区).{0,12}(?:事故|火灾|爆炸|停电|抗议|罢工)"""),
            Regex("""(?:警方|检方).{0,12}(?:逮捕|起诉|调查)"""),
            Regex("""(?:央行|中央银行|美联储).{0,20}(?:加息|降息|上调基准利率|下调基准利率|上调政策利率|下调政策利率)"""),
            Regex("""(?:城市|地铁).{0,12}罢工"""),
            Regex("""地方选举结果|市长选举结果|地方议会通过法案"""),
            Regex("""小规模军事演习|例行军事演习|边境例行部署"""),
            Regex("""局部停电|部分道路封闭|局部交通中断"""),
            Regex("""单一企业(?:发布|推出)新产品|公司发布新款手机""")
        ))
    )

    private val lowImpactRules = listOf(
        Regex("""(?:公司|厂商|品牌).{0,12}(?:发布|推出|展示)(?:新款|新产品|新品)"""),
        Regex("""(?:单一|一个).{0,12}市场.{0,12}(?:短暂|单日|短时).{0,10}(?:下跌|波动)"""),
        Regex("""单一交易日.{0,25}(?:下跌|波动)"""),
        Regex("""(?:小规模|单一目标|一个目标).{0,10}网络攻击.{0,20}(?:影响有限|未威胁|未造成)"""),
        Regex("""(?:推出|开放|上线).{0,18}(?:免费)?(?:课程|培训项目|公共教育项目)"""),
        Regex("""免费.{0,12}(?:课程|培训项目)"""),
        Regex("""新款(?:手机|汽车|电脑|家电)正式发布"""),
        Regex("""电影首映|新剧开播|音乐专辑发行|艺术展览开幕"""),
        Regex("""常规联赛(?:结束|赛果)|友谊赛(?:结束|结果公布)"""),
        Regex("""地方道路(?:短期)?维修|社区活动举行|学校举办校园活动""")
    )

    private val futureMarkers = listOf(
        "计划", "拟", "准备", "考虑", "威胁", "扬言", "可能", "或将", "预计将", "预计", "即将",
        "计划发动", "拟发动", "准备发动", "threatens to", "plans to", "may launch", "could launch"
    )
    private val completedMarkers = listOf(
        "已经", "已发生", "已实施", "已发动", "已签署", "已通过", "已经发生",
        "发生", "爆发", "造成", "导致", "实施", "发动", "入侵", "袭击", "瘫痪",
        "崩溃", "倒闭", "辞职", "签署", "通过", "确认", "宣布", "遭到", "被击中",
        "launched", "invaded", "signed", "collapsed", "resigned", "killed"
    )
    private val negationPattern = Regex("""(?:未|没有|并未|尚未|尚无|不曾|未曾|否认).{0,12}$""")
    private val futurePrefixPattern = Regex("""(?:计划|拟|准备|考虑|威胁|扬言|可能|或将|预计|希望|呼吁).{0,16}$""")

    private val deathPatterns = listOf(
        Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:死亡|死|遇难|丧生|killed|dead)"""),
        Regex("""(?:死亡人数|遇难人数)(?:增至|达到|为|升至)?\s*(\d[\d,，]*)""")
    )
    private val injuryPatterns = listOf(
        Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:受伤|伤|injured|wounded)"""),
        Regex("""(?:受伤人数|伤者)(?:增至|达到|为|超过|逾)?\s*(\d[\d,，]*)""")
    )
    private val incidentTerms = listOf(
        "爆炸", "爆炸事故", "火灾", "枪击", "袭击", "空袭", "地震", "洪水", "山火",
        "坠机", "空难", "列车脱轨", "踩踏", "冲突", "灾害", "事故", "屠杀",
        "explosion", "fire", "shooting", "attack", "earthquake", "flood", "crash", "disaster"
    )
    private val crossBorderScope = listOf("跨境", "多国", "多个国家", "国际范围", "跨国", "全球", "worldwide", "international")
    private val wideDisruption = listOf(
        "全国大范围", "多个主要城市", "多个省份", "全国范围", "全国性", "多地同时",
        "nationwide", "across the country", "multiple major cities"
    )
    private val criticalDisruption = listOf(
        "全国电网瘫痪", "全国通信网络瘫痪", "全国互联网中断", "国家金融体系崩溃",
        "全国交通系统瘫痪", "critical infrastructure collapsed", "nationwide grid collapse"
    )

    fun classify(title: String, summary: String = "", content: String = ""): ArticleImpactRating {
        val headline = normalize(title)
        val text = normalize(listOf(title, summary, content).filter { it.isNotBlank() }.joinToString("。"))
        if (text.isBlank()) return result(2, "报道没有提供可识别的事件内容。", "无可用材料")

        val matches = mutableListOf<String>()
        var eventLevel = 0
        var eventReason = ""

        rules.forEach { rule ->
            rule.patterns.forEach { pattern ->
                val match = pattern.findAll(text).firstOrNull { isRealizedMatch(text, it) }
                if (match != null) {
                    matches += match.value
                    if (rule.level > eventLevel) {
                        eventLevel = rule.level
                        eventReason = rule.description
                    }
                }
            }
        }

        val deaths = maxCount(text, deathPatterns)
        val injuries = maxCount(text, injuryPatterns)
        val casualtyLevel = if (incidentTerms.any(text::contains)) {
            when {
                deaths >= 1_000 -> 5
                deaths >= 100 || injuries >= 1_000 -> 4
                deaths >= 10 || injuries >= 100 -> 3
                deaths >= 1 || injuries >= 10 -> 2
                injuries > 0 -> 2
                else -> 0
            }
        } else 0

        if (deaths > 0 || injuries > 0) {
            matches += buildString {
                if (deaths > 0) append("报道所列死亡人数：").append(deaths).append("人")
                if (injuries > 0) {
                    if (isNotEmpty()) append("；")
                    append("报道所列受伤人数：").append(injuries).append("人")
                }
            }
        }

        if (criticalDisruption.any(text::contains)) {
            eventLevel = maxOf(eventLevel, 4)
            eventReason = "关键基础设施或国家级系统出现严重中断"
        } else if (wideDisruption.any(text::contains) && eventLevel >= 2) {
            eventLevel = maxOf(eventLevel, 3)
        }

        // Geographic reach is evidence, not an automatic severity upgrade.
        // Cross-border scope alone must not turn an otherwise level-3 event into level 4.
        val level = maxOf(eventLevel, casualtyLevel).coerceIn(1, 5)
        val futureOnly = futureMarkers.any(text::contains) && matches.isEmpty() &&
            eventLevel == 0 && casualtyLevel == 0
        val highConsequencePlan = listOf(
            "战争", "入侵", "军事", "核", "弹劾", "刑事责任", "宪法",
            "司法", "国家安全", "紧急状态", "主权", "全国"
        ).any(text::contains)
        val finalLevel = when {
            futureOnly && highConsequencePlan -> 2
            futureOnly -> 1
            level >= 3 -> level
            eventLevel > 0 || casualtyLevel > 0 -> level
            lowImpactRules.any { it.containsMatchIn(headline) } -> 1
            else -> 2
        }

        if (matches.isEmpty() && finalLevel == 2 && futureMarkers.any(text::contains) &&
            !completedMarkers.any(text::contains)
        ) {
            matches += "报道涉及计划、预测或威胁，未将尚未发生的后果计入等级"
        }
        if (matches.isEmpty() && finalLevel == 2) {
            matches += "当前规则未识别到明确的高等级影响信号；暂按有限影响处理，需结合报道完整事实复核"
        }

        val evidence = matches.distinct().take(5).joinToString("；")
        val rationale = buildString {
            append("按报道描述的事件性质、实际行动、影响范围及已出现的后果评估。")
            if (eventReason.isNotBlank()) append("识别到").append(eventReason).append("。")
            append("依据：").append(evidence).append("。")
            append("核实状态与影响等级分开；本评级不代表报道内容已被独立证实。")
        }
        return result(finalLevel, rationale, evidence)
    }

    private fun isRealizedMatch(text: String, match: MatchResult): Boolean {
        val prefix = text.substring(0, match.range.first).takeLast(20)
        if (negationPattern.containsMatchIn(prefix)) return false
        if (futurePrefixPattern.containsMatchIn(prefix)) return false
        if (futureMarkers.any(match.value::contains)) return false
        return true
    }

    private fun maxCount(text: String, patterns: List<Regex>): Int =
        patterns.flatMap { regex ->
            regex.findAll(text).mapNotNull { match ->
                match.groupValues.getOrNull(1)?.replace(",", "")?.replace("，", "")?.toIntOrNull()
            }.toList()
        }.maxOrNull() ?: 0

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\t\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun result(level: Int, rationale: String, evidence: String) = ArticleImpactRating(
        level = level,
        label = when (level) {
            5 -> "极高"
            4 -> "高"
            3 -> "中等"
            2 -> "低"
            else -> "极低"
        },
        rationale = rationale,
        evidence = evidence
    )
}
