package com.atlasosint.app.research

import com.atlasosint.app.data.ResearchQuestion
import com.atlasosint.app.data.ResearchSourcePlanItem

/** Offline rule-based planning. It recommends source classes, never invents specific URLs. */
internal object ResearchSourcePlanGenerator {
    private data class SourceRule(
        val category: String,
        val priority: Int,
        val reason: String,
        val hints: String,
        val signals: List<String>,
        val questionSignals: List<String>
    )

    private val rules = listOf(
        SourceRule("政府与官方原始文件", 1, "用于确认政策、决策、正式立场及原始事实。", "政府部门公告、法律法规、议会记录、官方报告、公开声明", listOf("政府","政策","总统","议会","选举","外交","制裁","法案","政权","政治","国家","政府公告"), listOf("决策","政策","官方","立场","程序","法律依据")),
        SourceRule("主流新闻报道", 1, "用于建立事件时间线、发现关键参与方并交叉核实公开事实。", "国际通讯社、国内外新闻机构、当地媒体的多方报道", listOf("事件","近期","最新","战争","冲突","袭击","抗议","谈判","访问","事故","发展"), listOf("时间线","发生","各方","最新状态","事件")),
        SourceRule("军事与安全公开资料", 1, "用于核实军事活动、部署变化、安全声明及相关能力信息。", "国防部门通报、军方公告、国际组织报告、公开影像与可验证现场资料", listOf("军事","军队","部队","武器","导弹","演习","部署","入侵","战争","冲突","防务","国防","基地","北约","袭击","军工"), listOf("军事行动","兵力","部署","能力","升级")),
        SourceRule("统计数据与数据库", 2, "用于量化规模、变化趋势和不同来源之间的差异。", "政府统计、国际组织数据库、央行数据、贸易与人口统计", listOf("经济","贸易","关税","通胀","利率","货币","债务","银行","市场","投资","出口","进口","人口","规模","趋势","价格"), listOf("指标","规模","趋势","变化幅度","影响")),
        SourceRule("法律与司法材料", 1, "用于核实法律依据、案件进程、裁判结果及各方正式主张。", "法院文书、检察机关公告、法律文本、国际法院及仲裁机构文件", listOf("法院","判决","起诉","诉讼","逮捕","调查","检察","法律","法案","审判","引渡","国际法"), listOf("法律依据","管辖","案件","司法","程序","证据")),
        SourceRule("学术研究与专业报告", 2, "用于补足背景、方法、长期趋势及专业领域解释。", "学术论文、研究机构报告、行业协会和专业机构研究", listOf("研究","技术","科技","人工智能","芯片","半导体","气候","能源","环境","产业","长期","影响"), listOf("背景","原因","机制","长期","影响","技术")),
        SourceRule("企业与行业一手资料", 2, "用于核实企业行为、供应链、产业能力和市场参与者回应。", "企业公告、财报、投资者材料、行业协会、供应商和客户公开资料", listOf("企业","公司","产业","供应链","投资","芯片","能源","出口","制造","市场"), listOf("企业","行业","供应链","产业链","市场反应","经济指标","指标","出口","贸易")),
        SourceRule("国际组织与非政府机构资料", 2, "用于获取跨国监测、现场评估、人道状况及独立观察。", "联合国机构、国际组织、观察团、人权与人道组织公开报告", listOf("国际","难民","人道","人权","冲突","移民","社会","环境","公共卫生"), listOf("受影响群体","社会回应","人道","外溢","独立")),
        SourceRule("地理空间与公开影像", 3, "在涉及地点、基础设施或现场变化时提供可视化交叉验证线索。", "公开卫星影像、地理空间数据、地图、经核验的现场影像", listOf("基地","部署","设施","基础设施","港口","机场","边境","火灾","洪水","森林","施工","卫星","现场"), listOf("地点","现场","部署","基础设施","地理")),
        SourceRule("社交平台与当事方公开材料", 3, "用于发现一手线索和当事方原始表述，但必须独立核验。", "当事方公开账号、记者现场发布、公开社交平台内容", listOf("声明","视频","现场","目击","抗议","社交","账号","舆论"), listOf("当事方","主张","现场","公众","回应"))
    )

    fun generate(objective: String, questions: List<ResearchQuestion>): List<ResearchSourcePlanItem> {
        val target = objective.trim()
        if (target.isBlank()) return emptyList()
        val questionText = questions.joinToString(" ") { it.text }
        val scored = rules.mapNotNull { rule ->
            val objectiveHits = rule.signals.count { target.contains(it, true) }
            val questionHits = rule.questionSignals.count { questionText.contains(it, true) }
            val score = objectiveHits * 2 + questionHits
            if (score == 0) null else Triple(rule, score, questions.filter { q ->
                rule.questionSignals.any { q.text.contains(it, true) } ||
                    rule.signals.any { q.text.contains(it, true) }
            }.map { it.text })
        }.sortedWith(compareBy<Triple<SourceRule, Int, List<String>>> { it.first.priority }.thenByDescending { it.second })

        val chosen = scored.take(7).map { (rule, _, related) ->
            ResearchSourcePlanItem(0, 0, rule.category, rule.reason, rule.hints,
                if (related.isEmpty()) questions.take(2).map { it.text } else related.take(4),
                rule.priority)
        }.toMutableList()

        val common = listOf(
            SourceRule("来源交叉核验", 1, "对关键事实进行多来源核对，识别矛盾、转载链和未经证实的说法。", "同一事实的原始发布方、独立报道、公开文件及反方材料", listOf("核验"), listOf("核验","证据","来源","冲突")),
            SourceRule("时间线与后续更新", 2, "持续确认事件先后顺序、状态变化和仍待证实的信息。", "带日期的公告、报道更新、数据库时间序列和后续官方说明", listOf("时间线"), listOf("时间线","最新状态","后续"))
        )
        common.forEach { rule ->
            if (chosen.none { it.category == rule.category }) {
                chosen += ResearchSourcePlanItem(0, 0, rule.category, rule.reason, rule.hints,
                    questions.filter { q -> rule.questionSignals.any { q.text.contains(it, true) } }.take(4).map { it.text },
                    rule.priority)
            }
        }
        if (chosen.isEmpty()) {
            chosen += ResearchSourcePlanItem(0, 0, "主流新闻报道", "先建立事件基本事实和时间线，再按发现的线索扩展来源。", "多家国际与当地新闻机构的独立报道", questions.take(4).map { it.text }, 1)
            chosen += ResearchSourcePlanItem(0, 0, "政府与官方原始文件", "核实相关机构的正式决定、公开立场和原始文件。", "政府部门公告、公开报告和正式声明", questions.take(4).map { it.text }, 1)
        }
        return chosen.distinctBy { it.category }.take(9)
    }
}
