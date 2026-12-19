package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Deterministic offline estimate of the impact described by a news report.
 * Verification status is metadata and never reduces the impact level.
 */
internal data class NewsEventRating(
    val level: Int,
    val label: String,
    val reason: String,
    val evidence: String,
    val scope: String,
    val verificationStatus: String,
    val eventStatus: String,
    val uncertainty: String
) {
    companion object {
        fun classify(title: String, summary: String = "", content: String = ""): NewsEventRating {
            val parts = listOf(title, summary, content).map(::normalize).filter(String::isNotBlank)
            val text = parts.joinToString("。")
            if (text.isBlank()) return result(1, "", "无法判定", "没有可供评级的新闻内容；这不是对某个事件影响的判断。", "输入为空")

            val eventStatus = when {
                contains(text, listOf("已结束", "已经结束", "当日恢复", "迅速恢复", "随后停火")) -> "已结束"
                contains(text, listOf("持续中", "仍在进行", "连续多日", "持续受影响")) -> "持续中"
                contains(text, listOf("已造成", "已经造成", "已导致", "已经发生", "已实施", "正式生效", "已签署", "爆炸造成", "跨境导弹袭击", "政变成功")) -> "已发生（报道另含后续风险描述）"
                contains(text, listOf("专家预测", "预测", "预计", "未来可能", "forecast", "projected")) -> "预测"
                contains(text, listOf("威胁", "扬言", "不排除使用", "警告称", "threatens", "warns")) -> "威胁/表态"
                contains(text, listOf("计划", "拟", "提议", "准备", "尚未通过", "尚未签署", "计划实施", "plans to", "proposed")) -> "计划/程序待进行"
                else -> "报道描述为已发生"
            }
            val verification = when {
                contains(text, listOf("仅有匿名转述", "匿名消息人士", "尚未独立核实", "未经证实", "无法确认事实真伪", "据称", "传闻", "unverified")) -> "尚未独立核实"
                contains(text, listOf("多来源确认", "多方证实", "已独立核实", "官方确认", "政府确认", "联合国确认", "法院确认", "confirmed by")) -> "报道明确提及确认信息"
                else -> "报道未提供独立核实信息"
            }

            val global = contains(text, listOf("全球", "世界范围", "全球范围", "worldwide", "global"))
            val crossBorder = contains(text, listOf("多个国家", "多国", "跨国", "跨境", "区域战争", "邻国", "multiple countries", "cross-border", "regional"))
            val national = contains(text, listOf("全国", "全国性", "国家级", "全国范围", "该国", "某国", "本国", "国内", "nationwide", "national"))
            val criticalSystem = contains(text, listOf("电网", "金融结算", "支付系统", "通信网络", "供水系统", "能源供应", "医疗系统", "关键基础设施", "国家核心系统", "national grid", "financial system", "critical infrastructure"))
            val severe = contains(text, listOf("瘫痪", "崩溃", "瓦解", "灾难性", "严重冲击", "严重中断", "大规模破坏", "长期失灵", "无法恢复", "collapse", "crippled", "catastrophic", "severe disruption"))
            val widespread = contains(text, listOf("多个主要城市", "多个地区", "多个行业", "大范围", "广泛影响", "持续数周", "持续数月", "multiple regions", "multiple sectors", "widespread"))

            val explicitlyRoutine = contains(text, listOf(
                "例行会晤", "常规人事任命", "季度产品更新", "日常会议", "常规公告",
                "没有政策变化", "未影响其他公共服务", "迅速扑灭且无伤亡",
                "routine meeting", "routine appointment"
            ))
            val limitedEvent = contains(text, listOf(
                "局部停电", "部分区域停电", "单一工厂停产", "单一企业", "单一机构",
                "短暂交火", "小规模网络攻击", "仅影响一处", "一个城市的部分区域",
                "limited outage", "single facility", "localized incident"
            ))
            val catastrophicGlobal = contains(text, listOf(
                "全球金融体系崩溃", "全球经济体系崩溃", "全球关键基础设施全面瘫痪",
                "全球核战争", "全球性灾难性后果", "全球社会运行严重失序",
                "global financial system collapse", "global nuclear war", "worldwide catastrophic"
            ))
            val regionalWar = contains(text, listOf(
                "多个国家发生持续军事行动", "多国直接交战", "战争扩大并卷入多个国家",
                "区域战争扩大", "全面入侵邻国", "多国卷入武装冲突", "地区战争爆发", "regional war", "multiple countries at war"
            ))
            val nationalSystemFailure = national && criticalSystem && severe
            val broadCrossBorderImpact = crossBorder && severe && (criticalSystem || widespread || regionalWar)
            val nationalMultiSectorImpact = national && widespread &&
                contains(text, listOf("交通", "医疗", "能源", "金融", "教育", "物流", "公共服务", "工业", "多个行业"))
            val majorNationalChange = national && contains(text, listOf(
                "政府垮台", "政变成功", "总统被罢免", "全国大选结果导致政权更替",
                "宪法修正案正式生效", "全国性法律正式生效", "国家进入紧急状态"
            ))
            val crossBorderMaterialChange = crossBorder && contains(text, listOf(
                "具有约束力的国际裁决", "签署和平协议", "正式实施制裁", "多国联合制裁",
                "出口限制已生效", "贸易协议已生效", "正式断绝外交关系"
            ))
            val regionalStrategicEvent = crossBorder && contains(text, listOf(
                "跨境军事打击", "导弹袭击", "入侵", "军事行动", "战争扩大", "武装冲突升级"
            ))
            val incident = contains(text, listOf("爆炸", "枪击", "袭击", "事故", "火灾", "地震", "洪水", "坠机", "空难", "列车脱轨", "踩踏", "explosion", "shooting", "attack", "crash", "earthquake", "flood", "fire"))
            val deaths = maxCount(text, listOf(
                Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:死亡|死|遇难|丧生|killed|dead)"""),
                Regex("""(?:死亡人数|遇难人数)(?:增至|达到|为|升至)?\s*(\d[\d,，]*)""")
            ))
            val injured = maxCount(text, listOf(
                Regex("""(?:逾|超过|近)?\s*(\d[\d,，]*)\s*(?:人)?\s*(?:受伤|伤|injured|wounded)"""),
                Regex("""(?:受伤人数|伤者)(?:增至|达到|为|超过|逾)?\s*(\d[\d,，]*)""")
            ))
            val casualtyLevel = if (incident) when {
                deaths >= 1_000 || injured >= 1_000 -> 5
                deaths >= 100 || injured >= 500 -> 4
                deaths >= 10 || injured >= 100 -> 3
                deaths > 0 || injured >= 10 -> 2
                else -> 0
            } else 0
            val nationalCollapse = contains(text, listOf(
                "金融体系崩溃", "货币崩溃", "银行体系崩溃", "全国经济崩溃",
                "financial system collapse", "currency collapse", "banking system collapse"
            ))
            val veryHighEvent = contains(text, listOf(
                "核战争爆发", "全球金融体系崩溃", "全球经济体系崩溃",
                "nuclear war begins", "global financial system collapse"
            )) || nationalCollapse
            val highEvent = contains(text, listOf(
                "全面战争爆发", "全面入侵", "政变成功", "军方发动政变成功",
                "政府垮台", "全国进入紧急状态", "全国通信网络瘫痪", "全国大范围停电",
                "全国金融系统瘫痪", "北约启动集体防御", "启动北约第五条",
                "多个国家宣布断绝外交关系", "实施资本管制", "全国性银行危机",
                "多家主要银行倒闭", "跨境导弹袭击", "跨境军事打击",
                "full-scale war", "successful coup", "capital controls imposed"
            ))
            val moderateEvent = contains(text, listOf(
                "全国大选结果", "总统选举结果", "议会选举结果", "国会选举结果",
                "总统宣布内阁改组", "总理宣布内阁改组", "下调基准利率",
                "上调基准利率", "央行宣布", "国家财政预算案", "签署停火协议",
                "签署和平协议", "宣布对某国实施新制裁", "实施新制裁",
                "国家级", "national election results", "national budget approved"
            ))
            val explicitlyLowImpact = explicitlyRoutine || contains(text, listOf(
                "新款智能手机", "发布新款手机", "新品发布", "product launch",
                "movie release", "明星恋情", "演唱会", "球赛结果"
            ))

            var level = when {
                veryHighEvent || (global && catastrophicGlobal) || casualtyLevel == 5 -> 5
                highEvent || broadCrossBorderImpact || nationalSystemFailure || regionalWar || casualtyLevel == 4 -> 4
                nationalMultiSectorImpact || majorNationalChange || crossBorderMaterialChange ||
                    regionalStrategicEvent || moderateEvent || casualtyLevel == 3 -> 3
                casualtyLevel == 2 -> 2
                limitedEvent || contains(text, listOf("停电", "停产", "数据泄露", "局部交火", "地方政策实施", "城市交通中断")) -> 2
                explicitlyLowImpact -> 1
                // Unrecognized reports are provisional level two, never silently level one.
                else -> 2
            }

            val hasRealizedImpact = contains(text, listOf(
                "已经发生", "已造成", "已导致", "已经实施", "正式生效", "已确认发生",
                "已发生", "已经发生", "已造成", "已经造成", "已导致", "已经实施", "正式生效", "已确认发生", "爆炸造成", "发动跨境导弹袭击", "跨境导弹袭击", "全面战争爆发", "政变成功", "死亡", "遇难", "受伤", "已签署",
                "has caused", "already occurred"
            ))
            val futureOnly = eventStatus in setOf("预测", "威胁/表态", "计划/程序待进行") && !hasRealizedImpact
            if (futureOnly) level = minOf(level, 2)

            val scope = when {
                global -> "全球"
                crossBorder -> "跨国/区域"
                national -> "国家/多地区"
                contains(text, listOf("城市", "省份", "地区", "区域", "city", "province")) -> "地区"
                else -> "局部或尚不明确"
            }
            val reason = when (level) {
                5 -> when {
                    casualtyLevel == 5 -> "报道所述事故造成极大规模人员伤亡，按伤亡规模评为五级。"
                    nationalCollapse -> "报道所述国家金融、货币或银行体系发生崩溃，属于极端系统性影响。"
                    else -> "报道描述全球范围的灾难性或关键系统性崩溃，达到极端影响门槛。"
                }
                4 -> when {
                    casualtyLevel == 4 -> "报道所述事故造成大规模人员伤亡，按伤亡规模评为四级。"
                    nationalSystemFailure -> "报道描述国家关键系统发生严重失灵，影响已超出局部且恢复困难。"
                    else -> "报道描述多个国家或重要区域遭受广泛、持续的严重冲击，或重大军事冲突实质扩大。"
                }
                3 -> if (casualtyLevel == 3) "报道所述事故造成显著人员伤亡，按伤亡规模评为三级。"
                    else "报道描述国家级多领域影响、重大制度变化或实质跨国后果，但尚未显示关键系统性崩溃。"
                2 -> if (futureOnly) "目前报道主要描述计划、威胁或预测；只评估公告/表态本身的现实影响，不提前计入未来后果。"
                    else if (explicitlyRoutine) "报道描述的是常规、轻微事件，未显示明显公共服务、政策或系统性后果。"
                    else "现有报道可见影响暂属局部或有限范围；由于事件描述或影响证据不完整，该等级为临时估计，不代表已证明影响轻微。"
                else -> "报道明确描述的影响轻微、局部且迅速受控。"
            }
            val evidence = listOf(title, summary, content).filter { it.isNotBlank() }.joinToString("。").take(500)
            val uncertainty = when {
                verification == "尚未独立核实" -> "按报道声称的影响评级；事实尚未独立核实，不代表相关事实已被证实。"
                futureOnly -> "事件尚处于计划、威胁或预测阶段，未将未来潜在后果计入当前影响。"
                level == 2 && !explicitlyRoutine && !limitedEvent -> "未识别到足以确认更高等级的具体后果；需结合完整正文和后续信息重新评估。"
                else -> "评级依据当前报道内容；后续出现新的影响事实时应重新评级。"
            }
            return NewsEventRating(level, labels.getValue(level), reason, evidence, scope, verification, eventStatus, uncertainty)
        }

        private fun result(level: Int, evidence: String, scope: String, reason: String, uncertainty: String) =
            NewsEventRating(level, labels.getValue(level), reason, evidence, scope, "报道未提供独立核实信息", "状态不明", uncertainty)

        private fun maxCount(text: String, patterns: List<Regex>): Int =
            patterns.flatMap { pattern ->
                pattern.findAll(text).mapNotNull { match ->
                    match.groupValues.getOrNull(1)?.replace(",", "")?.replace("，", "")?.toIntOrNull()
                }.toList()
            }.maxOrNull() ?: 0

        private fun normalize(value: String): String =
            Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

        private fun contains(text: String, phrases: List<String>) = phrases.any(text::contains)

        private val labels = mapOf(
            1 to "一级低影响", 2 to "二级有限影响", 3 to "三级显著影响",
            4 to "四级重大影响", 5 to "五级极端影响"
        )
    }
}
