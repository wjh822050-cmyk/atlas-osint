package com.atlasosint.app.research

data class InvestigationPlan(
    val investigationQuestions: List<String>,
    val informationNeeds: List<String>,
    val unresolvedQuestions: List<String>
)

/**
 * Builds an editable investigation plan from the saved first-stage research task.
 * This is a structured planning aid, not live research or verified factual content.
 */
object ResearchQuestionDecomposer {
    fun decompose(task: ResearchTask): InvestigationPlan {
        val subject = task.researchObject.ifBlank { "研究对象" }
        val topic = task.topics.ifBlank { "研究主题" }
        val time = task.timeRange.ifBlank { "已确定的时间范围" }
        val geography = task.geographicScope.ifBlank { "已确定的地理范围" }

        val questions = linkedSetOf<String>()
        questions += "事件／活动经过｜在" + time + "内，" + geography + "范围中，" + subject + "围绕" + topic + "发生或开展了哪些可以核实的关键事件或活动？"
        questions += "时间线与地点｜各关键节点分别发生于何时、何地？必须区分事件发生日期、信息发布日期和后续更新时间。"
        questions += "参与者与角色｜涉及哪些国家、组织、机构或人物？每一方实际做了什么，其角色由哪些公开材料支持？"
        questions += "参与方关系｜相关参与者之间存在什么合作、指挥、支持、竞争或利益关系？哪些关系有直接证据，哪些只是推断？"
        questions += "公开立场｜各主要参与方发布过哪些正式声明、政策文件或公开表态？表态在不同时间是否发生变化？"
        questions += "独立证据｜关键说法分别有哪些原始文件、数据、现场材料或独立来源支持？不同来源是否真正独立？"
        questions += "交叉核实｜哪些关键事实能由两个或以上相互独立的来源印证？哪些说法只有单一来源或当事方自述？"
        questions += "影响评估｜该事件或活动对" + geography + "及相关领域造成了哪些可观察影响？影响范围、持续时间和程度如何衡量？"
        questions += "分歧与反证｜不同来源对事件经过、参与者、原因或影响有哪些矛盾？是否存在能够推翻初步判断的反向证据？"
        questions += "未知信息｜目前缺少哪些关键事实、原始材料或数据？哪些问题因资料不可得而暂时无法回答？"

        task.coreQuestions.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(4)
            .forEach { questions += "第一步核心问题的调查化细化｜" + it }

        val informationNeeds = listOf(
            "事件与时间线资料：事件发生时间、地点、经过、关键节点；同时记录网页发布日期、原始材料日期和更新时间。",
            "参与者资料：国家、组织、机构和人物的准确名称、职务或身份、公开角色、具体行动及其证据出处。",
            "一手材料：政府或组织正式声明、法律／政策文件、会议记录、公告、统计数据、原始报告及可核验的原始链接。",
            "公开立场资料：各方原文表态、发布机构、发言人、发布日期、发布场合，以及前后立场变化。",
            "独立核验证据：独立媒体报道、学术研究、专业机构报告、公开数据库或可验证的现场资料；记录来源之间是否相互引用。",
            "影响与结果数据：相关领域的指标、统计口径、基准值、时间跨度、地理覆盖范围，以及能说明因果关系的材料。",
            "争议与反证材料：互相矛盾的说法、被质疑的证据、替代解释、无法确认的细节和可能推翻初步判断的资料。",
            "来源元数据：来源名称、原始网址、作者／发布机构、发布日期、事件发生日期、资料类型、原文摘录和访问状态。"
        )

        val unresolved = listOf(
            "实际事件经过、具体时间地点和影响尚待公开来源核实；当前拆解不代表这些事实已经成立。",
            "第一步识别出的研究对象和参与者候选，仍需核实其准确身份、实际参与程度及公开角色。",
            "各方公开表态是否完整、是否存在未公开材料，以及表态之间的差异，需要逐项调查。",
            "独立来源能否相互印证、是否存在共同上游来源或利益偏向，需要在采集资料后判断。",
            "资料缺失、来源无法访问、证据冲突和无法排除的替代解释，应保留为明确的未知项，不得用推测填补。"
        )

        return InvestigationPlan(
            investigationQuestions = questions.toList(),
            informationNeeds = informationNeeds,
            unresolvedQuestions = unresolved
        )
    }
}