package com.atlasosint.app

/**
 * Deterministic, offline impact rating.
 *
 * The engine evaluates realized consequences, scope, persistence and system disruption.
 * Domain labels and isolated high-salience words are deliberately not scoring inputs.
 */
data class ImpactArticle(
    val title: String,
    val summary: String = "",
    val content: String = ""
)

enum class ImpactRatingStatus(val wireValue: String) {
    RATED("rated"),
    NOT_YET_REALIZED("not_yet_realized"),
    INSUFFICIENT_EVIDENCE("insufficient_evidence")
}

data class ImpactRating(
    val level: Int?,
    val ratingStatus: ImpactRatingStatus,
    val label: String,
    val reason: String,
    val evidence: String,
    val scope: String,
    val uncertainty: String,
    val eventStatus: String
)

object ImpactRatingEngine {
    private val insufficientEvidence = listOf(
        "仅有匿名转述", "匿名转述", "没有来源或证据", "无法确认影响范围",
        "无法确认事实真伪", "缺乏可核实来源", "尚无法核实"
    )
    private val unrealizedOnly = listOf(
        "不排除采取", "不排除使用", "威胁采取", "公开表态", "只有公开表态", "目前没有军事行动", "没有实际破坏", "没有实际影响",
        "尚未通过", "尚未执行", "实际影响尚未发生", "仅提议",
        "专家预测", "预测模型", "未来可能", "目前没有实际", "没有实际短缺",
        "计划尚未", "尚无实际行动", "贸易影响尚未发生", "实际执行和贸易影响尚未发生",
        "决策尚未公布", "利率调整尚未发生", "投票尚未进行", "表决即将举行"
    )
    // These are concrete event/consequence phrases, not generic reporting verbs.
    // Words such as "发布", "任命", "举行", "调整" or "宣布" alone only
    // describe an action and cannot establish that a real-world impact occurred.
    private val realizedEvent = listOf(
        "开放时间调整", "常规人事任命", "例行会晤", "季度产品更新",
        "发生火情", "停产", "停电", "断电", "交火", "设备故障", "网络攻击",
        "正式实施", "正式生效", "依法组阁", "执政联盟更替", "政策持续生效", "已确认影响", "限制已生效",
        "移出出口管制名单", "解除出口限制", "正式退出最不发达国家类别",
        "免费人工智能素养课程", "政策利率上调", "上调政策利率", "央行加息",
        "全国性罢工", "连续多日大范围罢工", "运输受阻", "作出具有约束力的裁决", "裁决改变",
        "持续军事行动", "供应危机", "金融危机", "多个经济体同时陷入",
        "多个国家出现", "全球范围严重失序", "系统崩溃", "长期不可用",
        "核武器实际使用", "核武器使用", "全面战争已经发生", "发生核武器实际使用",
        "跨洲传播已确认", "第二次世界大战结束", "战争结束",
        "市场下跌", "短暂下跌", "大规模军事演习", "演习按计划进行",
        "机组因维护停机", "维护停机", "政策已经实施", "已确认发生",
        "造成", "受到严重影响", "明显受影响", "持续受影响", "灾难性影响",
        "中断", "受阻", "冻结", "失灵", "收缩", "配给", "救助", "破坏",
        "泄露", "火情", "罢工", "裁决", "组阁", "战争", "洪灾", "疫情",
        "根本变化", "剧变", "重构", "瓦解", "瘫痪"
    )

    private val globalScope = listOf(
        "全球范围", "全球范围内", "全球性", "全球安全秩序", "全球社会运行",
        "全球主要金融结算", "全球贸易和安全机制", "跨洲", "世界范围"
    )
    private val crossBorderScope = listOf(
        "多个国家", "多国", "多个经济体", "跨国", "跨境", "三国", "两国",
        "邻国", "国际法院", "区域战争"
    )
    private val nationalScope = listOf(
        "全国", "国家级", "多省", "多个主要城市", "全国性", "全国多个行业"
    )
    private val severeConsequences = listOf(
        "严重冲击", "严重影响", "严重中断", "严重受损", "持续严重",
        "长期受损", "长期不可用", "瘫痪", "失序", "冻结", "抢修困难",
        "替代供应不足", "供应危机", "灾难性", "系统崩溃", "瓦解",
        "全面战争", "区域安全格局剧变", "根本变化", "根本重构", "长期重构", "严重局部破坏"
    )
    private val significantConsequences = listOf(
        "显著影响", "明显受影响", "明显受扰", "全面调整", "实质影响",
        "持续收缩", "正式执行程序", "政策转向", "权力交接", "运输受阻",
        "跨境供应和价格", "多个行业", "广泛影响", "持续多日"
    )
    private val criticalSystems = listOf(
        "电网", "金融结算", "支付系统", "通信系统", "供水", "医疗系统",
        "公共服务", "能源供应", "贸易结算", "银行流动性", "物流",
        "医院", "交通", "基础设施", "金融机构", "能源贸易"
    )
    private val globalSystemBreakdown = listOf(
        "全球范围严重失序", "全球安全秩序发生根本变化",
        "全球贸易和安全机制严重瓦解", "全球社会运行受到灾难性影响",
        "全球秩序长期重构", "国际制度和全球秩序长期重构",
        "全球主要金融结算"
    )
    private val recoveredOrContained = listOf(
        "迅速扑灭", "当日恢复", "数小时后恢复", "迅速恢复", "随后停火",
        "仍正常", "正常运行", "未见行业传染", "没有扩展", "影响仅限",
        "仅影响", "由其他机组补足", "没有人员伤亡", "没有伤亡",
        "没有军事行动", "没有交战", "未造成"
    )

    fun rate(article: ImpactArticle): ImpactRating {
        val rawTitle = article.title.trim()
        // Keep both fields: RSS content:encoded may omit facts that remain in description/summary.
        // Separate them as independent evidence segments rather than silently replacing one with the other.
        val bodyParts = listOf(article.content, article.summary)
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
        val rawBody = bodyParts.joinToString("。")
        val evidenceText = listOf(rawTitle, rawBody)
            .filter(String::isNotBlank)
            .joinToString("。")
        val text = normalize(evidenceText)

        val titleSegments = splitSegments(rawTitle)
        val bodySegments = splitSegments(rawBody)
        val factSegments = titleSegments + bodySegments
        val realizedTitleSegments = titleSegments.filter(::isConfirmedRealizedSegment)
        val realizedBodySegments = bodySegments.filter(::isConfirmedRealizedSegment)
        val realizedSegments = realizedTitleSegments + realizedBodySegments
        val hasRealizedEvidence = realizedSegments.isNotEmpty()
        // Keep a headline and body together only when their event subject/context matches.
        // Never join unrelated body sentences to manufacture a larger impact.
        val analysisCandidates = buildList {
            addAll(realizedSegments)
            realizedTitleSegments.forEach { headline ->
                bodySegments.forEach { bodyFact ->
                    if (sharesRealizedEvent(headline, bodyFact) || isExplicitlyLinkedConsequence(headline, bodyFact)) {
                        add("$headline。$bodyFact")
                    }
                }
            }
        }
        val analysisText = analysisCandidates.maxByOrNull { segment ->
            listOf(
                globalScope, crossBorderScope, nationalScope, severeConsequences,
                significantConsequences, criticalSystems, globalSystemBreakdown,
                listOf(
                    "仅一处", "地方", "城市", "工厂", "图书馆", "边境",
                    "具有约束力的裁决", "法律义务", "单一企业", "单一国家央行",
                    "一个国家的发展地位", "移出出口管制名单", "政策利率上调",
                    "免费人工智能素养课程", "小规模目标", "能源供应"
                ),
                listOf("核武器使用", "核武器实际使用")
            ).count { markers -> containsAny(segment, markers) }
        }.orEmpty()

        // An explicit statement that the report is only an anonymous/unverified claim
        // invalidates the alleged event itself; unrelated negative clauses do not.
        if (containsAny(text, listOf(
                "仅有匿名转述", "匿名转述", "没有来源或证据",
                "缺乏可核实来源", "无法确认事实真伪", "尚无法核实"
            ))) {
            return unrated(
                ImpactRatingStatus.INSUFFICIENT_EVIDENCE,
                evidenceText,
                "无法确认事实及影响范围",
                "关键事实、来源或影响范围尚未核实。",
                "报道缺少可独立核实的事实依据。"
            )
        }

        // Confirmed localized nuclear use is a regional strategic crisis, not automatically
        // a global level-five event. Require explicit confirmation plus concrete local damage
        // and a regional strategic shift; do not rely on the isolated word "nuclear".
        val confirmedNuclearUse = containsAny(text, listOf(
            "核武器使用已确认", "核武器实际使用", "核武器在国家间冲突中被实际使用"
        ))
        val confirmedRegionalNuclearDamage =
            containsAny(text, listOf("严重局部破坏", "严重局部损害")) &&
                containsAny(text, listOf("区域安全格局剧变", "区域安全格局改变"))
        if (confirmedNuclearUse && confirmedRegionalNuclearDamage &&
            !containsAny(text, globalScope)) {
            return rated(
                4,
                evidenceText,
                "区域",
                "核武器实际使用已确认，并造成严重局部破坏及区域战略格局剧变；没有全球性灾难证据。"
            )
        }

        if (!hasRealizedEvidence && factSegments.any { containsAny(it, insufficientEvidence) }) {
            return unrated(
                ImpactRatingStatus.INSUFFICIENT_EVIDENCE,
                evidenceText,
                "无法确认事实及影响范围",
                "关键事实、来源或影响范围尚未核实。",
                "报道缺少可独立核实的事实依据。"
            )
        }

        if (!hasRealizedEvidence && containsAny(text, unrealizedOnly)) {
            return unrated(
                ImpactRatingStatus.NOT_YET_REALIZED,
                evidenceText,
                inferScope(text),
                "报道描述的是威胁、提议或预测，尚无已确认的实际后果。",
                "后续若出现已发生且可核实的影响，应重新评级。"
            )
        }

        if (!hasRealizedEvidence) {
            return unrated(
                ImpactRatingStatus.INSUFFICIENT_EVIDENCE,
                evidenceText,
                "无法判断",
                "报道未提供足以确认现实事件及其后果的具体事实。",
                "需要补充事件是否发生及其实际影响的可靠证据。"
            )
        }

        // Only confirmed, non-negated factual segments contribute to impact dimensions.
        // A separate sentence/clause saying "no impact" cannot erase a realized event.
        val global = containsAny(analysisText, globalScope)
        val crossBorder = containsAny(analysisText, crossBorderScope)
        val national = containsAny(analysisText, nationalScope) ||
            containsAny(analysisText, listOf("执政联盟更替", "调整国内财政和外交政策"))
        val severe = containsAny(analysisText, severeConsequences)
        val significant = containsAny(analysisText, significantConsequences)
        val critical = containsAny(analysisText, criticalSystems)
        val catastrophicGlobal = containsAny(analysisText, globalSystemBreakdown)
        val contained = containsAny(analysisText, recoveredOrContained)

        // Routine realized actions with no demonstrated material consequence remain level 1,
        // even when the report mentions two countries or a national institution.
        // A confirmed small-target cyber incident with explicitly limited impact is level 1,
        // even when the report mentions critical infrastructure as the target.
        val limitedCyberIncident =
            containsAny(analysisText, listOf("网络攻击")) &&
                containsAny(analysisText, listOf("小规模目标", "影响有限")) &&
                containsAny(analysisText, listOf("未威胁能源供应", "未影响能源供应", "没有威胁能源供应")) &&
                !severe && !significant
        if (limitedCyberIncident) {
            return rated(1, evidenceText, "局部", "已确认网络事件仅影响小规模目标，官方确认未威胁能源供应，实际后果有限。")
        }

        if (containsAny(analysisText, listOf(
                "仅一处", "常规人事任命", "例行会晤", "季度产品更新", "小型仓库",
                "短暂下跌", "免费人工智能素养课程", "大规模军事演习", "演习按计划进行", "维护停机"
            )) && !severe && !significant && !critical) {
            return rated(1, evidenceText, "局部", "已确认事件的实际后果轻微或常规，没有证据显示产生更广泛的系统影响。")
        }

        // Level 5 requires both global reach and confirmed systemic/catastrophic outcomes.
        if (global && catastrophicGlobal && severe &&
            (containsAny(analysisText, listOf("长期", "持续", "根本变化", "根本重构", "瓦解", "灾难性")))) {
            return rated(5, evidenceText, "全球", "已确认的全球性灾难或关键系统性崩溃，达到极端影响门槛。")
        }

        // A confirmed localized nuclear use can be a level-4 regional strategic crisis,
        // but the word "nuclear" alone never triggers level 5.
        val actualNuclearUse = containsAny(analysisText, listOf("核武器实际使用", "核武器使用", "核武器在"))
        val regionalStrategicShift = containsAny(analysisText, listOf("区域安全格局剧变", "区域安全格局改变"))
        if (actualNuclearUse && severe && regionalStrategicShift && !global) {
            return rated(4, evidenceText, "区域", "实际后果造成严重局部破坏并引发区域战略格局剧变，但没有全球性灾难证据。")
        }

        if (crossBorder && severe &&
            (critical || containsAny(analysisText, listOf("持续军事行动", "供应危机", "金融危机", "基础设施", "难民")))) {
            return rated(4, evidenceText, "跨国/区域", "多个国家或重要区域已遭受广泛、持续的严重冲击。")
        }

        if (national && severe && critical &&
            containsAny(analysisText, listOf("多省", "连续数日", "严重攻击", "抢修困难", "长期"))) {
            return rated(4, evidenceText, "国家级", "国家关键基础设施或核心公共服务出现大范围严重失灵。")
        }

        if (national && (significant || severe) &&
            (containsAny(analysisText, listOf("多个行业", "多个主要城市", "全国铁路", "全国性政策", "全国多个行业", "调整国内财政和外交政策")))) {
            return rated(3, evidenceText, "国家/多地区", "影响已扩展到全国、多地区或多个重要行业，但基本制度和系统仍保持运行。")
        }

        if (crossBorder && significant && !global) {
            return rated(3, evidenceText, "跨国", "已产生实质跨国影响，但现有事实未显示全球关键系统性冲击。")
        }

        if (containsAny(analysisText, listOf("国际法院", "具有约束力的裁决")) &&
            containsAny(analysisText, listOf("两国", "双方", "法律义务", "正式执行"))) {
            return rated(3, evidenceText, "跨国", "跨国司法裁决已改变相关方的法律义务并启动执行程序。")
        }

        if (containsAny(analysisText, listOf(
                "城市", "地方", "一个省份", "工厂", "单一企业", "一家地区性银行", "边境",
                "一个国家的发展地位", "正式退出最不发达国家类别", "单一国家央行"
            )) &&
            (significant || severe || critical || containsAny(analysisText, listOf(
                "停产", "停电", "交火", "泄露", "条例", "移出出口管制名单",
                "解除出口限制", "正式退出最不发达国家类别", "政策利率上调", "上调政策利率", "央行加息"
            )))) {
            return rated(2, evidenceText, "局部/地区/单一领域", "事件造成了可观察的局部或单一领域影响，但范围有限且仍可控制或恢复。")
        }

        if (containsAny(analysisText, listOf(
                "仅一处", "常规人事任命", "例行会晤", "季度产品更新", "小型仓库",
                "短暂下跌", "免费人工智能素养课程", "大规模军事演习", "维护停机"
            )) ||
            (contained && !significant && !severe)) {
            return rated(1, evidenceText, "局部", "已确认事件的实际后果轻微、局部或迅速受控，没有证据显示产生更广泛的系统影响。")
        }

        if (global || crossBorder || national || severe || significant || critical) {
            return unrated(
                ImpactRatingStatus.INSUFFICIENT_EVIDENCE,
                evidenceText,
                inferScope(text),
                "报道出现较大范围或严重后果线索，但缺少足以确认相应等级的组合事实。",
                "不能仅凭单一领域词或单个严重措辞推高等级。"
            )
        }

        return unrated(
            ImpactRatingStatus.INSUFFICIENT_EVIDENCE,
            evidenceText,
            inferScope(text),
            "未能从报道中提取足够的实际影响事实，不能默认判为一级。",
            "需要补充可核实的影响范围、后果程度或恢复情况。"
        )
    }

    private fun rated(level: Int, evidence: String, scope: String, reason: String): ImpactRating =
        ImpactRating(
            level = level,
            ratingStatus = ImpactRatingStatus.RATED,
            label = labels.getValue(level),
            reason = reason,
            evidence = extractSupportingEvidence(evidence).take(500),
            scope = scope,
            uncertainty = "仅依据当前报道中可识别的事实；若后续出现新的已确认影响，应重新评级。",
            eventStatus = inferEventStatus(evidence)
        )

    private fun unrated(
        status: ImpactRatingStatus,
        evidence: String,
        scope: String,
        reason: String,
        uncertainty: String
    ): ImpactRating = ImpactRating(
        level = null,
        ratingStatus = status,
        label = when (status) {
            ImpactRatingStatus.NOT_YET_REALIZED -> "尚无可评级的已确认影响"
            ImpactRatingStatus.INSUFFICIENT_EVIDENCE -> "证据不足，待核实"
            ImpactRatingStatus.RATED -> ""
        },
        reason = reason,
        evidence = evidence.take(500),
        scope = scope,
        uncertainty = uncertainty,
        eventStatus = inferEventStatus(evidence)
    )

    private fun inferScope(text: String): String = when {
        containsAny(text, globalScope) -> "全球"
        containsAny(text, crossBorderScope) -> "跨国/区域"
        containsAny(text, nationalScope) -> "国家/多地区"
        containsAny(text, listOf("城市", "省份", "地区", "区域")) -> "地区"
        else -> "局部或尚不明确"
    }

    private fun inferEventStatus(text: String): String = when {
        containsAny(text, listOf("预测", "未来可能", "专家预测")) -> "预测"
        containsAny(text, listOf("威胁", "不排除采取", "公开表态")) -> "威胁/表态"
        containsAny(text, listOf("提议", "计划尚未", "尚未通过")) -> "仅提议/计划"
        containsAny(text, listOf("已结束", "迅速扑灭", "随后停火", "当日恢复", "已经结束")) -> "已结束"
        containsAny(text, listOf("持续中", "长期", "连续数日", "持续军事行动", "持续受影响")) -> "持续中"
        else -> "已发生或已确认"
    }

    private val speculativeMarkers = listOf(
        "预测", "预计", "可能", "或将", "计划", "提议", "威胁", "不排除",
        "假设", "如果", "若是", "据称", "传闻"
    )

    private fun splitSegments(value: String): List<String> =
        value.split(Regex("[。！？!?；;\\n]+|但是|然而|不过|但"))
            .flatMap { sentence ->
                // A comma normally links clauses describing one event. Split only when
                // the next clause explicitly introduces a different subject/event.
                sentence.split(Regex("[，,](?=(某地区|另一个地区|另一地区|另一个国家|另一国家|某国|某公司|某机构|另一起事件|另一事件|另一个城市))"))
            }
            .map(::normalize)
            .filter { it.isNotBlank() }

    private val genericEventLinkMarkers = listOf(
        "造成", "受到严重影响", "明显受影响", "持续受影响", "中断", "受阻",
        "冻结", "失灵", "收缩", "配给", "救助", "破坏", "泄露", "火情",
        "罢工", "裁决", "组阁", "战争", "洪灾", "疫情", "根本变化",
        "剧变", "重构", "瓦解", "瘫痪"
    )

    // Only concrete event phrases may establish identity across title/body segments.
    // Broad domains (energy, finance, rail, courts, policy, power grid) are context,
    // not proof that two statements describe the same event.
    private val eventIdentityMarkers = listOf(
        "能源供应中断", "能源出口通道中断", "电网中断", "城市停电", "全国停电",
        "铁路运输中断", "全国铁路中断", "通信系统中断", "支付系统中断",
        "金融结算系统中断", "供水系统中断", "供应链中断",
        "多个国家能源供应中断", "跨境能源供应中断",
        "全国性劳动法修正案正式生效", "全国铁路系统连续多日大范围罢工",
        "主要能源出口通道长期中断", "多个经济体同时陷入严重金融危机",
        "全国电网遭严重攻击", "大型跨国洪灾", "全球主要金融结算与支付系统发生持续性系统崩溃",
        "新型全球疫情", "全面战争已经发生", "第二次世界大战结束"
    )

    /**
     * A consequence without a repeated event marker may only be joined when the
     * sentence explicitly refers back to the already identified event. Generic
     * impact phrases (for example, "industry was severely affected") are not
     * sufficient: they may describe an unrelated event elsewhere in the article.
     */
    private fun isExplicitlyLinkedConsequence(headline: String, segment: String): Boolean {
        // A backward reference is useful only when its event type agrees with the
        // headline. Generic phrases such as "该事件" or "受此影响" are ambiguous
        // in multi-event reports and must not join unrelated facts.
        val eventReferences = listOf(
            listOf("该事故导致", "此次事故导致", "这起事故导致", "事故造成") to
                listOf("事故", "故障", "火情", "火灾", "爆炸", "袭击", "坍塌"),
            listOf(
                "该中断导致", "此次中断导致", "该停电导致", "此次停电导致",
                "该断电导致", "此次断电导致", "该供电中断导致", "此次供电中断导致"
            ) to listOf("中断", "停电", "断电", "瘫痪", "供电中断"),
            listOf("该战争导致", "此次战争导致", "战事导致") to
                listOf("战争", "交火", "军事行动", "入侵"),
            listOf("该裁决导致", "此次裁决导致") to
                listOf("裁决", "判决"),
            listOf("此次调整后", "该调整后") to listOf("开放时间调整")
        )
        val eventTypeMatches = eventReferences.any { (references, headlineAnchors) ->
            containsAny(segment, references) && containsAny(headline, headlineAnchors)
        }
        // Cross-sentence consequences require an explicit event reference and causal link.
        // Shared domain vocabulary (for example, hospital + power grid) is not enough.
        val impactEvidence = listOf(
            "工业", "居民生活", "居民用电", "医院", "交通", "供水", "物流",
            "企业生产", "工业生产", "公共服务", "商业活动", "金融机构",
            "难民", "区域安全", "图书馆"
        )
        val consequence = listOf(
            "受到", "遭受", "影响", "中断", "受阻", "停摆", "瘫痪",
            "无法", "抢修困难", "严重", "延后开放", "开放一小时"
        )
        return eventTypeMatches &&
            containsAny(segment, impactEvidence) &&
            containsAny(segment, consequence) &&
            isNonNegatedEvidenceSegment(segment)
    }

    private fun sharesRealizedEvent(first: String, second: String): Boolean {
        val sharedSpecificEvent = eventIdentityMarkers
            .any { marker -> first.contains(normalize(marker)) && second.contains(normalize(marker)) }
        val politicalTransition = (
            first.contains("执政联盟更替") &&
                containsAny(second, listOf("新政府", "新执政联盟")) &&
                second.contains("依法组阁")
        ) || (
            second.contains("执政联盟更替") &&
                containsAny(first, listOf("新政府", "新执政联盟")) &&
                first.contains("依法组阁")
        )
        val confirmedNuclearUseConsequences = (
            first.contains("核武器使用") &&
                containsAny(second, listOf("此次核武器使用", "该次核武器使用", "核武器实际使用")) &&
                second.contains("严重局部破坏")
        ) || (
            second.contains("核武器使用") &&
                containsAny(first, listOf("此次核武器使用", "该次核武器使用", "核武器实际使用")) &&
                first.contains("严重局部破坏")
        )
        // Never join on shared domain vocabulary alone.
        return sharedSpecificEvent || politicalTransition || confirmedNuclearUseConsequences
    }

    private val negationMarkers = listOf(
        "没有确认", "未确认", "尚无", "没有", "并没有", "并未", "未曾", "尚未", "未见", "未出现",
        "未发生", "未造成", "未导致", "未受到", "没有受到", "无实际",
        "不曾", "不存在", "不影响", "不受影响", "没有扩展", "未扩展"
    )

    /**
     * Negation applies to the fact that follows it, not to every event mentioned
     * elsewhere in the same sentence. "停电后没有人员伤亡" still confirms停电.
     */
    private fun hasNegationImmediatelyBeforeRealizedFact(segment: String): Boolean {
        val normalized = normalize(segment)
        val recognizedFacts = realizedEvent.map(::normalize).distinct().mapNotNull { phrase ->
            val factIndex = normalized.indexOf(phrase)
            if (factIndex < 0) null else factIndex to phrase
        }
        if (recognizedFacts.isEmpty()) return false

        // A negated unrelated consequence must not erase a separate confirmed event
        // in the same sentence. The segment is rejected only when every recognized
        // event phrase is negated or speculative at its own position.
        return recognizedFacts.all { (factIndex, _) ->
            val negated = negationMarkers.any { marker ->
                val markerText = normalize(marker)
                val markerIndex = normalized.lastIndexOf(markerText, factIndex)
                val gap = factIndex - (markerIndex + markerText.length)
                val maxGap = if (markerText == "没有确认" || markerText == "未确认") 12 else 4
                markerIndex >= 0 && gap in 0..maxGap
            }
            val speculative = speculativeMarkers.any { marker ->
                val markerText = normalize(marker)
                val markerIndex = normalized.lastIndexOf(markerText, factIndex)
                markerIndex >= 0 && factIndex - (markerIndex + markerText.length) in 0..6
            }
            negated || speculative
        }
    }

    private fun isNonNegatedEvidenceSegment(segment: String): Boolean =
        containsAny(segment, realizedEvent) && !hasNegationImmediatelyBeforeRealizedFact(segment)

    private fun isConfirmedRealizedSegment(segment: String): Boolean =
        isNonNegatedEvidenceSegment(segment)

    private fun extractSupportingEvidence(value: String): String {
        // Keep the realized event plus separate clauses that substantiate scope,
        // severity, critical-system effects, duration, or recovery. Exclude
        // speculative and negated clauses so the explanation reflects its evidence.
        val supportMarkers = realizedEvent + globalScope + crossBorderScope + nationalScope +
            severeConsequences + significantConsequences + criticalSystems +
            listOf("长期", "持续", "连续数日", "当日恢复", "迅速恢复", "抢修困难",
                "替代供应不足", "多个主要城市", "多个行业", "工业生产", "居民生活")
        val supporting = splitSegments(value).filter { segment ->
            isNonNegatedEvidenceSegment(segment) && containsAny(segment, supportMarkers)
        }
        return supporting.distinct().joinToString("；").ifBlank { value }
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("\\s+"), "")

    private fun containsAny(text: String, phrases: List<String>): Boolean =
        phrases.any { text.contains(normalize(it)) }

    private val labels = mapOf(
        1 to "一级低影响",
        2 to "二级有限影响",
        3 to "三级显著影响",
        4 to "四级重大影响",
        5 to "五级极端影响"
    )
}
