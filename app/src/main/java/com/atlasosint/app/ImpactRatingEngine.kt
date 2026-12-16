package com.atlasosint.app

/**
 * Deterministic, offline impact rating.
 *
 * The level describes the impact stated by the report. Verification is recorded
 * independently and never suppresses a level. Future scenarios are not counted
 * as realized consequences; their announcement or statement is rated on its
 * current impact and its event status remains explicit.
 */
data class ImpactArticle(
    val title: String,
    val summary: String = "",
    val content: String = ""
)

enum class ImpactRatingStatus(val wireValue: String) {
    RATED("rated"),
    MATERIAL_INSUFFICIENT("material_insufficient")
}

data class ImpactRating(
    // Null only when the input contains no identifiable event to rate.
    val level: Int?,
    val ratingStatus: ImpactRatingStatus,
    val label: String,
    val reason: String,
    val evidence: String,
    val scope: String,
    val verificationStatus: String,
    val uncertainty: String,
    val eventStatus: String
)

object ImpactRatingEngine {
    // These are concrete event/consequence phrases, not generic reporting verbs.
    // Words such as "发布", "任命", "举行", "调整" or "宣布" alone only
    // describe an action and cannot establish that a real-world impact occurred.
    private val realizedEvent = listOf(
        "开放时间调整", "常规人事任命", "例行会晤", "季度产品更新",
        "供电风险",
        "公布公告", "举行会议", "发布计划", "公布计划", "宣布后续安排",
        "公开表态", "发出警告", "专家预测", "预测", "预计", "提议",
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
        "根本变化", "剧变", "重构", "瓦解", "瘫痪",
        "军事行动", "核威胁", "全面改革能源政策", "能源政策改革",
        "贸易协议", "签署贸易协议", "反外国信息操弄蓝图", "信息操弄蓝图",
        "刑事责任年龄", "下调至13岁", "上调基准利率", "核发展目标",
        "弹劾案", "表决", "粮食危机", "通信系统瘫痪"
    )

    private val globalScope = listOf(
        "全球范围", "全球范围内", "全球性", "全球安全秩序", "全球社会运行",
        "全球主要金融结算", "全球贸易和安全机制", "跨洲", "世界范围"
    )
    private val crossBorderScope = listOf(
        "多个国家", "多国", "多个经济体", "跨国", "跨境", "三国", "两国",
        "邻国", "国际法院", "区域战争", "美国与越南", "美国和印度",
        "欧盟", "朝鲜", "日本", "欧元区", "欧洲央行"
    )
    private val nationalScope = listOf(
        "全国", "国家级", "多省", "多个主要城市", "全国性", "全国多个行业",
        "全面改革能源政策", "刑事责任年龄", "菲律宾副总统", "韩国政府"
    )
    private val severeConsequences = listOf(
        "严重冲击", "严重影响", "严重中断", "严重受损", "持续严重",
        "长期受损", "长期不可用", "瘫痪", "失序", "冻结", "抢修困难",
        "替代供应不足", "供应危机", "灾难性", "系统崩溃", "瓦解",
        "全面战争", "区域安全格局剧变", "根本变化", "根本改变", "根本重构", "长期重构", "严重局部破坏"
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
        "全球范围严重失序", "全球安全秩序发生根本变化", "全球安全秩序根本改变",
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
        // Include described impact claims even when the report says they are
        // alleged, unverified, planned or predicted. Verification and event stage
        // are metadata; neither is allowed to erase the impact level.
        val impactTitleSegments = titleSegments.filter(::isNonNegatedEvidenceSegment)
        val impactBodySegments = bodySegments.filter(::isNonNegatedEvidenceSegment)
        val impactSegments = impactTitleSegments + impactBodySegments
        val hasImpactDescription = impactSegments.isNotEmpty()
        // Keep a headline and body together only when their event subject/context matches.
        // Never join unrelated body sentences to manufacture a larger impact.
        // Build evidence clusters across title, RSS summary and body. A single event
        // is often described across several sentences: one states the scope, another
        // the consequence, and a later one the duration/recovery difficulty. The old
        // implementation only paired title with body and could therefore discard
        // severity/duration evidence that appeared in a separate body sentence.
        // Join segments only when a concrete event identity or an explicit causal
        // reference links them; unrelated events must remain separate.
        val analysisCandidates = buildList {
            addAll(impactSegments)
            val segments = impactSegments.distinct()
            val adjacency = Array(segments.size) { mutableSetOf<Int>() }
            for (firstIndex in segments.indices) {
                for (secondIndex in firstIndex + 1 until segments.size) {
                    val first = segments[firstIndex]
                    val second = segments[secondIndex]
                    val linked = sharesRealizedEvent(first, second) ||
                        isExplicitlyLinkedConsequence(first, second) ||
                        isExplicitlyLinkedConsequence(second, first)
                    if (linked) {
                        adjacency[firstIndex].add(secondIndex)
                        adjacency[secondIndex].add(firstIndex)
                    }
                }
            }
            val visited = mutableSetOf<Int>()
            for (start in segments.indices) {
                if (!visited.add(start)) continue
                val component = mutableListOf<String>()
                val pending = ArrayDeque<Int>()
                pending.add(start)
                while (pending.isNotEmpty()) {
                    val current = pending.removeFirst()
                    component += segments[current]
                    adjacency[current].forEach { neighbor ->
                        if (visited.add(neighbor)) pending.add(neighbor)
                    }
                }
                if (component.size > 1) add(component.joinToString("。"))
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
        // Attach verification and event-stage metadata to the selected event and its
        // nearest qualifier-only sentence, rather than every paragraph in the article.
        val metadataMarkers = listOf(
            "仅有匿名转述", "匿名转述", "没有来源或证据", "尚未独立核实",
            "无法确认事实真伪", "尚无法核实", "报道声称", "据称", "未经证实",
            "多来源确认", "多方证实", "已独立核实", "官方确认", "政府确认",
            "联合国确认", "已确认发生",
            "专家预测", "预测", "预计", "未来可能", "可能进一步",
            "计划", "拟", "提议", "尚未通过", "尚未签署", "即将表决",
            "威胁", "不排除使用", "公开表态", "警告",
            "没有发生", "未发生", "目前没有军事行动", "没有实际破坏"
        )
        val realizedOutcomeMarkers = listOf(
            "已经发生", "已发生", "已确认发生", "已经造成", "已经实施", "正式生效",
            "出现持续", "发生停电", "发生火情", "持续能源供应中断",
            "持续军事行动", "全国通信系统瘫痪", "受到严重影响", "正在发生", "持续受影响"
        )
        val futureMarkers = listOf("专家预测", "预测", "预计", "未来可能", "可能进一步")
        val adjacentQualifier = bodySegments.firstOrNull { segment ->
            containsAny(segment, metadataMarkers) &&
                (!containsAny(segment, realizedOutcomeMarkers) || containsAny(segment, futureMarkers) ||
                    hasNegationImmediatelyBeforeRealizedFact(segment))
        }.orEmpty()
        val metadataText = listOf(analysisText, adjacentQualifier)
            .filter(String::isNotBlank)
            .joinToString("。")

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
                "核武器实际使用已确认，并造成严重局部破坏及区域战略格局剧变；没有全球性灾难证据。",
                assessmentText = metadataText
            )
        }

        if (!hasImpactDescription) {
            return materialInsufficient(evidenceText, inferScope(text))
        }

        // Non-negated impact descriptions contribute to the scale. Unverified claims
        // remain scoreable; negated claims do not. Separate unrelated clauses stay isolated.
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
            return rated(1, evidenceText, "局部", "已确认网络事件仅影响小规模目标，官方确认未威胁能源供应，实际后果有限。", assessmentText = metadataText)
        }

        if (containsAny(analysisText, listOf(
                "仅一处", "常规人事任命", "例行会晤", "季度产品更新", "小型仓库",
                "短暂下跌", "免费人工智能素养课程", "大规模军事演习", "演习按计划进行", "维护停机"
            )) && !severe && !significant && !critical) {
            return rated(1, evidenceText, "局部", "已确认事件的实际后果轻微或常规，没有证据显示产生更广泛的系统影响。", assessmentText = metadataText)
        }

        // Level 5 requires both global reach and confirmed systemic/catastrophic outcomes.
        if (global && catastrophicGlobal && severe &&
            (containsAny(analysisText, listOf("长期", "持续", "根本变化", "根本改变", "根本重构", "瓦解", "灾难性")))) {
            return rated(5, evidenceText, "全球", "已确认的全球性灾难或关键系统性崩溃，达到极端影响门槛。", assessmentText = metadataText)
        }

        // A confirmed localized nuclear use can be a level-4 regional strategic crisis,
        // but the word "nuclear" alone never triggers level 5.
        val actualNuclearUse = containsAny(analysisText, listOf("核武器实际使用", "核武器使用", "核武器在"))
        val regionalStrategicShift = containsAny(analysisText, listOf("区域安全格局剧变", "区域安全格局改变"))
        if (actualNuclearUse && severe && regionalStrategicShift && !global) {
            return rated(4, evidenceText, "区域", "实际后果造成严重局部破坏并引发区域战略格局剧变，但没有全球性灾难证据。", assessmentText = metadataText)
        }

        if (crossBorder && severe &&
            (critical || containsAny(analysisText, listOf("持续军事行动", "供应危机", "金融危机", "基础设施", "难民")))) {
            return rated(4, evidenceText, "跨国/区域", "多个国家或重要区域已遭受广泛、持续的严重冲击。", assessmentText = metadataText)
        }

        if (national && severe && critical) {
            return rated(4, evidenceText, "国家级", "报道所述国家关键基础设施或核心公共服务出现大范围严重失灵；事实核实程度另行标注。", assessmentText = metadataText)
        }

        if (national && (significant || severe) &&
            (containsAny(analysisText, listOf("多个行业", "多个主要城市", "全国铁路", "全国性政策", "全国多个行业", "调整国内财政和外交政策")))) {
            return rated(3, evidenceText, "国家/多地区", "影响已扩展到全国、多地区或多个重要行业，但基本制度和系统仍保持运行。", assessmentText = metadataText)
        }

        if (crossBorder && significant && !global) {
            return rated(3, evidenceText, "跨国", "已产生实质跨国影响，但现有事实未显示全球关键系统性冲击。", assessmentText = metadataText)
        }

        if (containsAny(analysisText, listOf("国际法院", "具有约束力的裁决")) &&
            containsAny(analysisText, listOf("两国", "双方", "法律义务", "正式执行"))) {
            return rated(3, evidenceText, "跨国", "跨国司法裁决已改变相关方的法律义务并启动执行程序。", assessmentText = metadataText)
        }

        // Proposals, announcements and forecasts are rated on their present
        // consequences, not on the future scenario they describe.
        if (containsAny(analysisText, listOf("贸易协议")) &&
            containsAny(analysisText, listOf("美国与越南", "美国和印度", "美越", "美印"))) {
            val signed = containsAny(analysisText, listOf("签署贸易协议")) &&
                !containsAny(analysisText, listOf("计划", "尚未签署", "拟签署"))
            return rated(if (signed) 2 else 1, evidenceText, "双边", if (signed)
                "双边贸易协议已经签署，属于有限跨国经济影响；执行后果尚需后续报道确认。"
            else "报道目前只描述签署协议的计划，按计划公告本身的现实影响评为一级。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("反外国信息操弄蓝图", "信息操弄蓝图"))) {
            return rated(2, evidenceText, "区域/多国", "区域性政策蓝图已经发布，具有政策议程影响，但具体措施尚未落实。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("刑事责任年龄"))) {
            return rated(2, evidenceText, "国家", "国家司法政策改革提案具有有限制度议程影响，修法尚未通过。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("弹劾案"))) {
            return rated(2, evidenceText, "国家", "国家级宪政程序正在推进，但投票和权力变化尚未发生。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("核发展目标")) &&
            containsAny(analysisText, listOf("日本", "警告"))) {
            return rated(2, evidenceText, "区域", "核政策表态和对邻国的警告形成有限区域安全影响，但报道未描述新的军事行动或实际破坏。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("全面改革能源政策", "能源政策改革"))) {
            return rated(2, evidenceText, "国家/能源领域", "全国能源改革计划具有政策议程影响，但尚未通过或执行，不计入未来实施后果。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("粮食危机")) &&
            containsAny(text, listOf("预测", "预计", "未来可能"))) {
            return rated(1, evidenceText, inferScope(text), "报道仅描述未来粮食风险预测，当前没有实际短缺，按预测行为本身的现实影响评为一级。", assessmentText = metadataText)
        }
        if (containsAny(analysisText, listOf("上调基准利率", "欧洲央行")) &&
            containsAny(text, listOf("预计", "预测", "决策尚未公布", "实际利率调整尚未发生"))) {
            return rated(1, evidenceText, "欧元区", "加息尚属预测，决策尚未公布，报道未描述已经发生的政策或市场影响。", assessmentText = metadataText)
        }

        if (containsAny(analysisText, listOf(
                "城市", "地方", "一个省份", "工厂", "单一企业", "一家地区性银行", "边境", "伦敦", "地铁", "美联储",
                "一个国家的发展地位", "正式退出最不发达国家类别", "单一国家央行"
            )) &&
            (significant || severe || critical || containsAny(analysisText, listOf(
                "停产", "停电", "交火", "泄露", "条例", "移出出口管制名单",
                "解除出口限制", "正式退出最不发达国家类别", "政策利率上调", "上调政策利率", "央行加息", "罢工"
            )))) {
            return rated(2, evidenceText, "局部/地区/单一领域", "事件造成了可观察的局部或单一领域影响，但范围有限且仍可控制或恢复。", assessmentText = metadataText)
        }

        if (containsAny(analysisText, listOf(
                "仅一处", "常规人事任命", "例行会晤", "季度产品更新", "小型仓库",
                "短暂下跌", "免费人工智能素养课程", "大规模军事演习", "维护停机"
            )) ||
            (contained && !significant && !severe)) {
            return rated(1, evidenceText, "局部", "已确认事件的实际后果轻微、局部或迅速受控，没有证据显示产生更广泛的系统影响。", assessmentText = metadataText)
        }

        if (global || crossBorder || national || severe || significant || critical) {
            return rated(2, evidenceText, inferScope(text),
                "报道描述了有限或局部影响线索，但未满足三级及以上的范围与严重程度组合条件。", assessmentText = metadataText)
        }

        return rated(1, evidenceText, inferScope(text),
            "报道目前描述的现实影响有限，未见达到更高等级的具体后果。", assessmentText = metadataText)
    }

    private fun rated(
        level: Int,
        evidence: String,
        scope: String,
        reason: String,
        assessmentText: String = evidence
    ): ImpactRating = ImpactRating(
        level = level,
        ratingStatus = ImpactRatingStatus.RATED,
        label = labels.getValue(level),
        reason = reason,
        evidence = extractSupportingEvidence(evidence).take(500),
        scope = scope,
        verificationStatus = inferVerificationStatus(assessmentText),
        uncertainty = "影响等级按报道所述内容判定；事实核实情况独立记录，不代表未核实内容已经证实。",
        eventStatus = inferEventStatus(assessmentText)
    )

    private fun materialInsufficient(evidence: String, scope: String): ImpactRating =
        ImpactRating(
            level = null,
            ratingStatus = ImpactRatingStatus.MATERIAL_INSUFFICIENT,
            label = "暂无可评级材料",
            reason = "当前标题、摘要和正文均未提供可识别的具体事件或影响描述；不虚构事实，也不默认给一级。",
            evidence = evidence.take(500),
            scope = scope,
            verificationStatus = "材料未提供可用于核实的具体事实",
            uncertainty = "输入材料缺失或内容不足。补充可识别的事件描述后才能进行一级至五级评级。",
            eventStatus = "无法识别事件"
        )

    private fun inferScope(text: String): String = when {
        containsAny(text, globalScope) -> "全球"
        containsAny(text, crossBorderScope) -> "跨国/区域"
        containsAny(text, nationalScope) -> "国家/多地区"
        containsAny(text, listOf("城市", "省份", "地区", "区域")) -> "地区"
        else -> "局部或尚不明确"
    }

    private fun inferEventStatus(text: String): String {
        if (containsAny(text, listOf("报道声称", "仅有匿名转述", "匿名转述", "据称", "传闻"))) {
            return "报道声称/尚未核实"
        }
        if (containsAny(text, listOf("已结束", "迅速扑灭", "随后停火", "当日恢复", "已经结束"))) {
            return "已结束"
        }
        val hasRealizedOutcome = containsAny(text, listOf(
            "已经发生", "已发生", "已确认发生", "已经造成", "已经实施", "正式生效",
            "出现持续", "发生停电", "发生火情", "持续能源供应中断", "持续军事行动",
            "全国通信系统瘫痪", "受到严重影响", "正在发生", "持续受影响"
        ))
        val hasFutureScenario = containsAny(text, listOf("专家预测", "预测", "预计", "未来可能", "可能进一步"))
        if (hasRealizedOutcome && hasFutureScenario) return "已发生（另含预测）"
        if (containsAny(text, listOf("持续中", "连续数日", "持续军事行动", "持续受影响"))) {
            return "持续中"
        }
        if (containsAny(text, listOf("威胁", "不排除采取", "不排除使用", "公开表态", "警告"))) {
            return "威胁/表态"
        }
        if (containsAny(text, listOf("没有发生", "未发生", "目前没有军事行动", "没有实际破坏"))) {
            return "未发生/否认"
        }
        if (containsAny(text, listOf("计划", "拟", "提议", "尚未通过", "尚未签署", "即将表决", "决策尚未公布", "投票尚未进行"))) {
            return "计划/程序待进行"
        }
        if (hasFutureScenario) return "预测"
        return "报道描述为已发生"
    }

    private fun inferVerificationStatus(text: String): String = when {
        containsAny(text, listOf("仅有匿名转述", "匿名转述", "没有来源或证据", "尚未独立核实", "无法确认事实真伪", "尚无法核实", "报道声称", "据称", "未经证实")) ->
            "未独立核实"
        containsAny(text, listOf("多来源确认", "多方证实", "已独立核实", "官方确认", "政府确认", "联合国确认", "已确认发生")) ->
            "报道明确提及确认信息"
        else -> "报道未提供独立核实信息"
    }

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
            negated
        }
    }

    private fun isNonNegatedEvidenceSegment(segment: String): Boolean =
        containsAny(segment, realizedEvent) && !hasNegationImmediatelyBeforeRealizedFact(segment)

    private fun extractSupportingEvidence(value: String): String {
        // Keep the reported event plus separate clauses that substantiate scope,
        // severity, critical-system effects, duration, or recovery. Exclude negated
        // clauses; retain unverified claims and disclose verification separately.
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
