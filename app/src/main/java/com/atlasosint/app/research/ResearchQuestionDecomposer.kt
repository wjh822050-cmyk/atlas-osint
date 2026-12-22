package com.atlasosint.app.research

/**
 * Deterministic, fully offline decomposition.
 *
 * The rules identify likely domains and investigation angles. They deliberately
 * avoid claiming facts about the target; generated questions remain hypotheses
 * for the researcher to verify and edit.
 */
internal object ResearchQuestionDecomposer {
    private data class Rule(
        val domain: String,
        val signals: List<String>,
        val angles: List<Pair<String, String>>
    )

    private val rules = listOf(
        Rule("政治与政策", listOf("政府", "政策", "总统", "议会", "选举", "政党", "外交", "制裁", "法案", "政权", "政治", "外交部"), listOf(
            "决策主体与过程" to "哪些机构和关键决策者参与了相关决策，决策权限与过程如何分布？",
            "政策目标与动因" to "相关政策或行动公开宣称的目标是什么，可能还涉及哪些国内外动因？",
            "执行与落实" to "政策通过哪些法律、行政、财政或外交手段落实，执行进度如何？",
            "各方立场" to "政府、反对派、盟友及受影响群体分别持有什么立场，有哪些可核实的分歧？"
        )),
        Rule("军事与安全", listOf("军事", "军队", "部队", "武器", "导弹", "演习", "部署", "入侵", "战争", "冲突", "防务", "国防", "基地", "北约", "袭击", "军工"), listOf(
            "行动与部署变化" to "相关军事行动、兵力部署或装备活动具体发生了什么变化，哪些信息有独立来源佐证？",
            "参与方与能力" to "涉及哪些国家、组织或部队，各方公开可确认的能力与资源是什么？",
            "战略目的与约束" to "各方公开表达的目标是什么，受到哪些地理、后勤、政治或法律条件约束？",
            "升级与外溢风险" to "事件可能通过哪些机制扩大或外溢，哪些迹象能够支持或反驳这种判断？"
        )),
        Rule("经济与金融", listOf("经济", "贸易", "关税", "制裁", "通胀", "利率", "货币", "债务", "银行", "市场", "投资", "出口", "进口", "能源价格", "股价", "财政"), listOf(
            "规模与趋势" to "相关经济指标的基准值、当前变化幅度和持续时间分别是什么？",
            "传导机制" to "影响通过哪些产业、供应链、金融或财政渠道传导？",
            "受影响主体" to "哪些国家、行业、企业或群体受到影响，影响是否存在明显差异？",
            "政策与市场反应" to "政府、央行、企业和市场参与者采取了哪些应对措施，效果如何验证？"
        )),
        Rule("科技与产业", listOf("人工智能", "芯片", "半导体", "技术", "科技", "算力", "模型", "数据", "网络安全", "电池", "通信", "供应链", "研发", "出口管制"), listOf(
            "技术与产品事实" to "涉及的技术、产品或能力具体是什么，已公开验证的性能边界在哪里？",
            "研发与控制主体" to "哪些机构或企业掌握关键研发、制造、专利和供应环节？",
            "产业链影响" to "上游供给、制造、下游应用及替代方案会受到什么影响？",
            "竞争与限制" to "相关竞争优势、技术瓶颈、监管限制和可替代路径分别是什么？"
        )),
        Rule("法律与司法", listOf("法院", "判决", "起诉", "诉讼", "逮捕", "调查", "检察", "法律", "法案", "审判", "引渡", "国际法"), listOf(
            "法律依据与管辖" to "相关行动依据哪些法律条文，涉及何种司法管辖或法律争议？",
            "程序与关键节点" to "案件或法律程序目前处于什么阶段，已经发生哪些可核实的程序节点？",
            "当事方主张与证据" to "各方提出了哪些主张，公开证据分别支持到什么程度？",
            "可能后果" to "可能产生哪些法律责任、制度影响或后续程序，哪些仍存在不确定性？"
        )),
        Rule("社会与公共事务", listOf("社会", "抗议", "示威", "罢工", "移民", "人口", "教育", "住房", "就业", "民众", "舆论", "公共卫生"), listOf(
            "受影响群体" to "哪些群体直接受到影响，影响在地区、年龄或职业之间有何差异？",
            "原因与背景" to "有哪些结构性背景和直接诱因，现有证据能否区分相关性与因果关系？",
            "规模与变化" to "事件或现象的规模如何测量，长期趋势与短期波动分别是什么？",
            "社会回应" to "公众、社会组织和公共机构分别如何回应，是否出现持续性变化？"
        )),
        Rule("能源与环境", listOf("能源", "石油", "天然气", "电力", "核电", "气候", "环境", "矿产", "稀土", "碳排放", "水资源"), listOf(
            "供给与基础设施" to "相关资源的产量、运输、储备和基础设施状况如何？",
            "价格与依赖关系" to "哪些地区或行业存在依赖，供需变化如何影响价格与安全？",
            "政策与地缘影响" to "相关政策、跨境关系和战略竞争如何影响资源流动？",
            "长期风险" to "存在哪些环境、技术、投资或转型风险，哪些指标可持续跟踪？"
        ))
    )

    private val universalAngles = listOf(
        "时间线与最新状态" to "关键事件按时间顺序如何发展，目前已经确认的最新状态是什么？",
        "来源与证据核验" to "哪些原始文件、当事方材料和独立来源能够核实核心事实，来源之间有何冲突？",
        "影响与后续观察" to "事件已经产生哪些可观察影响，接下来哪些具体信号值得持续跟踪？"
    )

    fun decompose(objective: String): List<String> {
        val target = objective.trim().trimEnd('。', '？', '?', '！', '!')
        if (target.isBlank()) return emptyList()

        val matched = rules.mapNotNull { rule ->
            val score = rule.signals.count { target.contains(it, ignoreCase = true) }
            if (score == 0) null else rule to score
        }.sortedWith(compareByDescending<Pair<Rule, Int>> { it.second }.thenBy { rules.indexOf(it.first) })

        val selected = matched.take(2).flatMap { it.first.angles }.take(6)
        val angles = (selected + universalAngles).distinctBy { it.first }.take(8)
        return angles.map { (dimension, question) ->
            "$dimension：围绕“$target”，$question"
        }.distinct()
    }
}
