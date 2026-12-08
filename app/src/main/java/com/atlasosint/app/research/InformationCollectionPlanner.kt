package com.atlasosint.app.research

import org.json.JSONArray
import org.json.JSONObject

data class InformationCollectionPlan(
    val workstreams: List<CollectionWorkstream>,
    val generalRules: List<String>,
    val excludedSources: List<String>
)

data class CollectionWorkstream(
    val title: String,
    val relatedQuestions: List<String>,
    val instructions: String
)

/**
 * Produces a source-collection plan from the saved investigation questions.
 * This is local planning logic only: it does not search the web or claim that
 * any source has already been found or verified.
 */
object InformationCollectionPlanner {
    fun plan(task: ResearchTask): InformationCollectionPlan {
        val questions = (task.investigationQuestions.ifEmpty { task.coreQuestions })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val grouped = linkedMapOf<String, MutableList<String>>()
        questions.forEach { question ->
            val title = classify(question)
            grouped.getOrPut(title) { mutableListOf() }.add(question)
        }
        if (grouped.isEmpty()) {
            grouped["核心问题专项调查"] = mutableListOf(
                task.originalQuestion.ifBlank { "需要进一步明确的研究问题" }
            )
        }

        val topicContext = listOf(
            task.topics,
            task.originalQuestion,
            task.researchFocus
        ).joinToString(" ")
        val domainChannels = domainSpecificChannels(topicContext)

        val workstreams = grouped.map { (title, relatedQuestions) ->
            CollectionWorkstream(
                title = title,
                relatedQuestions = relatedQuestions.distinct(),
                instructions = instructionsFor(title, domainChannels)
            )
        }

        return InformationCollectionPlan(
            workstreams = workstreams,
            generalRules = listOf(
                "先按调查问题逐项搜集，不要把所有来源类别一股脑儿检索；每个来源必须对应一个明确的信息需求。",
                "正式声明、法律文件、监管决定和统计数据优先回到发布机构的原始页面；媒体报道用于发现线索、补充背景和独立核对，不替代原始文件。",
                "同一通讯社稿件的转载、引用同一份新闻稿的文章或共同依赖同一上游材料的网页，属于共同上游来源，不得简单计为多个独立来源。",
                "记录来源名称、发布机构或作者、原始网址、资料类型、发布日期、事件发生日期、采集日期、涉及地区及对应调查问题。",
                "保留原文、关键数据和必要上下文；区分事实记录、来源观点、分析推断和暂时无法确认的信息。",
                "遇到来源冲突时并列保存各方材料、时间差异和证据限制，不以来源数量直接代替可靠性判断。"
            ),
            excludedSources = listOf(
                "与当前调查问题无关的来源类别，不为追求数量而纳入。",
                "没有可追溯出处的转载、重复聚合页和无法确认原始发布者的内容；如其本身是研究对象，则单独标明用途。",
                "未经独立核实的社交媒体传言，不作为已确认事实。",
                "需要绕过访问控制、付费墙或其他限制才能取得的非公开内容；只使用合法可访问的公开资料。"
            )
        )
    }

    private fun classify(question: String): String {
        return when {
            question.containsAny("公开立场", "正式声明", "公开表态", "政策文件") ->
                "各方公开立场"
            question.containsAny("参与者", "实际做了什么", "角色", "参与方关系", "合作", "指挥") ->
                "参与者与关系"
            question.containsAny("影响评估", "造成了哪些", "影响范围", "影响程度", "影响与结果") ->
                "影响与结果"
            question.containsAny("分歧", "反证", "替代解释", "相互矛盾", "推翻初步判断") ->
                "分歧与反证"
            question.containsAny("独立证据", "交叉核实", "相互独立", "印证") ->
                "独立核验"
            question.containsAny("时间线", "关键事件", "事件经过", "发生于何时", "关键节点") ->
                "事件经过与时间线"
            else -> "核心问题专项调查"
        }
    }

    private fun instructionsFor(title: String, domainChannels: List<String>): String {
        val base = when (title) {
            "各方公开立场" -> """
                优先级：高
                优先渠道：各国政府公开资料；国际组织公开资料；相关机构的正式公告、会议记录和政策文件。
                辅助渠道：新闻媒体及通讯社，用于定位声明、补充发布背景和核对时间，不替代声明原文。
                重点收集：发布主体、原文、发言人或签署机构、发布日期、发布场合、适用范围及前后立场变化。
                交叉核验：打开发布机构原始页面或文件；对照不同参与方的同期表态，区分正式立场与媒体转述。
            """.trimIndent()
            "参与者与关系" -> """
                优先级：高
                优先渠道：各国政府公开资料；国际组织公开资料；涉及企业或行业主体时使用企业及行业公开资料。
                辅助渠道：新闻媒体及通讯社；学术论文和研究机构；非政府组织及专业机构。
                重点收集：主体的准确名称、公开身份、职务或组织归属、可证实的行动、公开授权或合作文件。
                交叉核验：分别核实身份、实际行动和关系依据；不能仅因同场出现、被同篇报道提及或存在接触就认定存在指挥、控制或合作关系。
            """.trimIndent()
            "事件经过与时间线" -> """
                优先级：高
                优先渠道：新闻媒体及通讯社；事件相关各国政府公开资料；涉及跨国事件时参考国际组织公开资料。
                辅助渠道：学术论文和研究机构；非政府组织及专业机构；与事件相关的其他合法公开记录。
                重点收集：关键节点、地点、事件发生时间、最初发布者、原始材料及后续更正。
                交叉核验：分开记录事件发生日期、报道发布日期和网页更新时间；优先寻找不同采集链条的独立材料，检查报道是否只是转载同一消息。
            """.trimIndent()
            "独立核验" -> """
                优先级：高
                优先渠道：可追溯的原始文件与公共数据；学术论文和研究机构；非政府组织及专业机构的独立调查材料。
                辅助渠道：新闻媒体及通讯社；相关政府或国际组织公开资料，用于核对原始主张和数据口径。
                重点收集：能直接支持或反驳关键说法的文件、数据、方法说明、原始记录和可复核证据。
                交叉核验：追查每份材料的原始出处、采集方法和共同上游来源；区分独立印证、重复转述和当事方单方陈述。
            """.trimIndent()
            "影响与结果" -> """
                优先级：中
                优先渠道：官方统计与公共数据；国际组织公开资料；涉及市场或产业时使用企业及行业公开资料。
                辅助渠道：学术论文和研究机构；非政府组织及专业机构；新闻媒体及通讯社。
                重点收集：影响指标、统计口径、基准期、时间跨度、地理范围、样本限制和可比较数据。
                交叉核验：核对数据定义和发布时间；比较不同机构的统计口径；区分相关性、直接结果和已经得到证据支持的因果关系。
            """.trimIndent()
            "分歧与反证" -> """
                优先级：高
                优先渠道：争议各方的原始声明和文件；法律、司法和监管资料；可直接复核的公共记录或数据。
                辅助渠道：新闻媒体及通讯社；学术论文和研究机构；非政府组织及专业机构。
                重点收集：相互矛盾的具体主张、各自证据、时间差异、被质疑材料、替代解释及可能推翻初步判断的资料。
                交叉核验：对争议点逐项比较原文与证据，不按立场或来源数量预先判定真伪；记录仍无法解决的分歧。
            """.trimIndent()
            else -> """
                优先级：按问题重要性确定
                优先渠道：根据该项具体问题选择最接近的一手公开资料；学术论文和研究机构；相关政府或国际组织公开资料。
                辅助渠道：新闻媒体及通讯社；非政府组织及专业机构；在涉及企业或产业时使用企业及行业公开资料。
                重点收集：能够直接回答所关联调查问题的事实记录、数据、原始文件、发布主体和适用范围。
                交叉核验：先确认资料是否直接回答问题，再检查原始出处、发布日期、资料局限及其他独立材料。
            """.trimIndent()
        }

        val domainNote = if (domainChannels.isEmpty()) {
            "领域补充：当前主题未识别出明确的专项资料类别；先按上述问题类型搜集，必要时由用户补充。"
        } else {
            "领域补充：" + domainChannels.joinToString("；") +
                "。只在与本方向有关时使用，不自动扩展为全量搜索。"
        }
        return "$base\n$domainNote"
    }

    private fun domainSpecificChannels(context: String): List<String> {
        val result = mutableListOf<String>()
        if (context.containsAny("军事", "国防", "军队", "安全", "武装冲突", "战争")) {
            result += "国防与安全部门公开资料、国际安全组织和专业安全研究机构报告"
        }
        if (context.containsAny("外交", "政治", "选举", "政府", "外交政策")) {
            result += "外交部门、议会、选举管理机构及国际组织的正式记录"
        }
        if (context.containsAny("经济", "金融", "贸易", "市场", "企业", "产业", "投资")) {
            result += "国家统计机构、中央银行、监管披露、企业公告和行业协会数据"
        }
        if (context.containsAny("法律", "司法", "法院", "诉讼", "法规", "监管")) {
            result += "法律法规官方数据库、法院公开判决和监管机关决定或公告"
        }
        if (context.containsAny("科技", "技术", "科学", "人工智能", "专利")) {
            result += "学术论文、技术标准组织、专利公开资料和企业技术文档"
        }
        if (context.containsAny("健康", "医疗", "疾病", "公共卫生")) {
            result += "国家公共卫生机构、国际卫生组织、同行评审研究和专业机构"
        }
        if (context.containsAny("环境", "气候", "灾害", "人道", "自然资源")) {
            result += "环境与统计机构、联合国相关机构、公开灾害数据和专业 NGO 报告"
        }
        return result.distinct()
    }

    private fun String.containsAny(vararg terms: String): Boolean =
        terms.any { contains(it, ignoreCase = true) }
}

/** JSON persistence for the optional third-stage plan stored on each local task. */
object CollectionPlanJson {
    fun encode(plan: InformationCollectionPlan): String {
        val streamArray = JSONArray()
        plan.workstreams.forEach { stream ->
            streamArray.put(
                JSONObject()
                    .put("title", stream.title)
                    .put("relatedQuestions", JSONArray(stream.relatedQuestions))
                    .put("instructions", stream.instructions)
            )
        }
        return JSONObject()
            .put("workstreams", streamArray)
            .put("generalRules", JSONArray(plan.generalRules))
            .put("excludedSources", JSONArray(plan.excludedSources))
            .toString()
    }

    fun decode(raw: String): InformationCollectionPlan? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val streamArray = root.optJSONArray("workstreams") ?: JSONArray()
            val streams = (0 until streamArray.length()).mapNotNull { index ->
                streamArray.optJSONObject(index)?.let { item ->
                    val title = item.optString("title").trim()
                    val instructions = item.optString("instructions").trim()
                    val questionArray = item.optJSONArray("relatedQuestions") ?: JSONArray()
                    val questions = (0 until questionArray.length())
                        .map { questionArray.optString(it).trim() }
                        .filter { it.isNotBlank() }
                    if (title.isNotBlank() && instructions.isNotBlank()) {
                        CollectionWorkstream(title, questions, instructions)
                    } else null
                }
            }
            fun readList(key: String): List<String> {
                val array = root.optJSONArray(key) ?: JSONArray()
                return (0 until array.length())
                    .map { array.optString(it).trim() }
                    .filter { it.isNotBlank() }
            }
            if (streams.isEmpty()) null else InformationCollectionPlan(
                workstreams = streams,
                generalRules = readList("generalRules"),
                excludedSources = readList("excludedSources")
            )
        }.getOrNull()
    }
}
