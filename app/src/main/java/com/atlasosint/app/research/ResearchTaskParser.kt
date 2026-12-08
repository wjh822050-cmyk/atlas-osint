package com.atlasosint.app.research

import java.time.LocalDate

/**
 * Local deterministic extraction for the first task-intake stage.
 * Results are candidates, not verified facts, and remain editable.
 */
object ResearchTaskParser {
    private data class Alias(val canonical: String, val values: List<String>)

    private val topicAliases = linkedMapOf(
        "政治" to listOf("政治", "选举", "政党", "政府", "议会", "politic", "election", "government", "parliament"),
        "军事" to listOf("军事", "军队", "部队", "战争", "冲突", "部署", "武器", "military", "armed forces", "war", "conflict", "deployment"),
        "外交" to listOf("外交", "国际关系", "制裁", "会谈", "峰会", "条约", "diplomacy", "sanction", "summit", "treaty"),
        "经济" to listOf("经济", "贸易", "通胀", "关税", "产业", "gdp", "economy", "trade", "inflation", "tariff"),
        "金融" to listOf("金融", "银行", "股市", "债券", "汇率", "finance", "banking", "stock market", "currency", "bond"),
        "科技" to listOf("科技", "人工智能", "芯片", "半导体", "科研", "technology", "artificial intelligence", "semiconductor", "chip"),
        "能源" to listOf("能源", "石油", "天然气", "电力", "油气", "energy", "oil", "natural gas", "electricity"),
        "社会" to listOf("社会", "抗议", "罢工", "移民", "人口", "教育", "医疗", "society", "protest", "strike", "migration"),
        "安全" to listOf("安全", "情报", "反恐", "网络攻击", "网络安全", "security", "intelligence", "terrorism", "cyberattack")
    )

    private val countries = listOf(
        Alias("中国", listOf("中国", "中华人民共和国", "China", "PRC")),
        Alias("美国", listOf("美国", "美利坚", "United States", "USA", "U.S.")),
        Alias("俄罗斯", listOf("俄罗斯", "俄方", "Russia", "Russian Federation")),
        Alias("乌克兰", listOf("乌克兰", "Ukraine")),
        Alias("英国", listOf("英国", "United Kingdom", "UK", "Britain")),
        Alias("法国", listOf("法国", "France")),
        Alias("德国", listOf("德国", "Germany")),
        Alias("日本", listOf("日本", "Japan")),
        Alias("韩国", listOf("韩国", "South Korea", "Republic of Korea")),
        Alias("朝鲜", listOf("朝鲜", "北朝鲜", "North Korea")),
        Alias("印度", listOf("印度", "India")),
        Alias("巴基斯坦", listOf("巴基斯坦", "Pakistan")),
        Alias("伊朗", listOf("伊朗", "Iran")),
        Alias("以色列", listOf("以色列", "Israel")),
        Alias("巴勒斯坦", listOf("巴勒斯坦", "Palestine")),
        Alias("土耳其", listOf("土耳其", "Türkiye", "Turkey")),
        Alias("沙特阿拉伯", listOf("沙特阿拉伯", "沙特", "Saudi Arabia")),
        Alias("澳大利亚", listOf("澳大利亚", "Australia")),
        Alias("加拿大", listOf("加拿大", "Canada")),
        Alias("巴西", listOf("巴西", "Brazil")),
        Alias("墨西哥", listOf("墨西哥", "Mexico")),
        Alias("意大利", listOf("意大利", "Italy")),
        Alias("西班牙", listOf("西班牙", "Spain")),
        Alias("荷兰", listOf("荷兰", "Netherlands")),
        Alias("波兰", listOf("波兰", "Poland")),
        Alias("越南", listOf("越南", "Vietnam")),
        Alias("印度尼西亚", listOf("印度尼西亚", "印尼", "Indonesia")),
        Alias("菲律宾", listOf("菲律宾", "Philippines")),
        Alias("泰国", listOf("泰国", "Thailand")),
        Alias("缅甸", listOf("缅甸", "Myanmar"))
    )

    private val organizations = listOf(
        Alias("北大西洋公约组织（北约）", listOf("北约", "NATO", "North Atlantic Treaty Organization")),
        Alias("联合国", listOf("联合国", "United Nations")),
        Alias("欧盟", listOf("欧盟", "European Union")),
        Alias("东盟", listOf("东盟", "ASEAN", "Association of Southeast Asian Nations")),
        Alias("七国集团（G7）", listOf("七国集团", "G7")),
        Alias("二十国集团（G20）", listOf("二十国集团", "G20")),
        Alias("世界卫生组织（WHO）", listOf("世界卫生组织", "WHO", "World Health Organization")),
        Alias("世界贸易组织（WTO）", listOf("世界贸易组织", "WTO", "World Trade Organization")),
        Alias("欧佩克（OPEC）", listOf("欧佩克", "OPEC")),
        Alias("国际货币基金组织（IMF）", listOf("国际货币基金组织", "IMF")),
        Alias("世界银行", listOf("世界银行", "World Bank")),
        Alias("非洲联盟", listOf("非洲联盟", "非盟", "African Union"))
    )

    private val regions = linkedMapOf(
        "全球" to listOf("全球", "全世界", "worldwide", "global"),
        "欧洲" to listOf("欧洲", "欧陆", "Europe"),
        "东亚" to listOf("东亚", "East Asia"),
        "东南亚" to listOf("东南亚", "Southeast Asia"),
        "中东" to listOf("中东", "Middle East"),
        "非洲" to listOf("非洲", "Africa"),
        "南亚" to listOf("南亚", "South Asia"),
        "亚太地区" to listOf("亚太", "亚太地区", "Asia-Pacific"),
        "南海地区" to listOf("南海", "South China Sea"),
        "北极地区" to listOf("北极", "Arctic")
    )

    fun parse(input: String, today: LocalDate = LocalDate.now()): ResearchTaskDraft {
        val question = input.trim()
        require(question.isNotEmpty()) { "请先输入研究问题" }

        val foundCountries = countries.filter { alias ->
            alias.values.any { matchesAlias(question, it) }
        }.map { it.canonical }.distinct()
        val foundOrganizations = organizations.filter { alias ->
            alias.values.any { matchesAlias(question, it) }
        }.map { it.canonical }.distinct()

        val detectedEntities = (foundCountries + foundOrganizations).distinct()
        val researchObject = when {
            detectedEntities.isNotEmpty() -> detectedEntities.joinToString("、")
            question.contains("某个国家") || question.contains("哪个国家") -> "某个国家（待明确）"
            question.contains("某个组织") || question.contains("哪个组织") -> "某个组织（待明确）"
            question.contains("某项政策") || question.contains("国际政策") -> "某项政策（待明确）"
            question.contains("某个事件") || question.contains("哪个事件") -> "某个事件（待明确）"
            question.contains("某个人") || question.contains("哪个人") -> "某个人（待明确）"
            question.contains("某家公司") || question.contains("哪家企业") -> "企业或公司（待明确）"
            else -> "待明确研究对象"
        }

        val foundTopics = topicAliases.filterValues { words ->
            words.any { matchesAlias(question, it) }
        }.keys.toList()
        val topics = foundTopics.takeIf { it.isNotEmpty() }?.joinToString("、") ?: "待确认研究主题"

        val foundRegions = regions.filterValues { words ->
            words.any { matchesAlias(question, it) }
        }.keys.toList()
        val geography = when {
            foundRegions.contains("全球") -> "全球"
            foundRegions.isNotEmpty() -> foundRegions.joinToString("、")
            foundCountries.isNotEmpty() -> foundCountries.joinToString("、")
            question.contains("相关国家") -> "相关国家（待明确）"
            else -> "待确认地理范围"
        }

        val title = if (!researchObject.contains("待明确")) {
            researchObject + "：" + (foundTopics.joinToString("/").ifBlank { "专题" }) + "研究"
        } else {
            question.replace(Regex("[\\r\\n\\t ]+"), " ").let { clean ->
                if (clean.length > 32) clean.take(32) + "…" else clean
            }
        }

        val timeRange = detectTimeRange(question, today)
        val researchOverview = buildString {
            append("研究目标：回答“").append(question).append("”。\n")
            append("初步研究对象：").append(researchObject).append("。\n")
            append("初步研究主题：").append(topics).append("。\n")
            append("时间范围：").append(timeRange).append("。\n")
            append("地理范围：").append(geography).append("。\n\n")
            append("生成方式：根据输入文本执行本地规则识别。当前没有联网检索，因此背景事实、事件进展、时间线和参与者尚未核实。")
        }
        val potentialActors = if (detectedEntities.isEmpty()) {
            "目前没有从问题中识别出明确实体。后续只将有公开来源支持的国家、组织、机构或人物列为参与方，并注明其公开角色。"
        } else {
            "问题中识别到的实体：${detectedEntities.joinToString("、")}。\n这些是待检索的研究对象或关联实体候选，不代表已确认的事件参与者。实际参与者及其角色必须由公开来源核实。"
        }
        val researchFocus = listOf(
            "确认研究对象的准确名称、定义及研究边界。",
            "建立时间线，区分事件发生日期、信息发布日期和后续更新日期。",
            "识别相关国家、组织、机构和人物，并记录有来源支持的公开角色。",
            "对重要事实进行多来源交叉核对，标记矛盾、证据缺口和待确认信息。",
            "区分来源直接陈述、来源观点与研究分析推断。",
            "本框架由本机规则生成，尚未联网检索；不得把待确认项当作已核实结论。"
        ).joinToString("\n")

        return ResearchTaskDraft(
            title = title.ifBlank { "新研究任务" },
            originalQuestion = question,
            researchObject = researchObject,
            topics = topics,
            timeRange = timeRange,
            geographicScope = geography,
            coreQuestions = buildCoreQuestions(question),
            researchFocus = researchFocus,
            researchOverview = researchOverview,
            potentialActors = potentialActors
        )
    }

    private fun matchesAlias(text: String, alias: String): Boolean {
        // Apply token boundaries only to short, all-uppercase ASCII abbreviations.
        // Chinese aliases such as "北约" and "军事" must use normal substring matching.
        val isShortAsciiAbbreviation =
            alias.length <= 4 && alias.all { it in 'A'..'Z' }
        if (isShortAsciiAbbreviation) {
            val pattern = "(?i)(?<![A-Z0-9])" + Regex.escape(alias) + "(?![A-Z0-9])"
            return Regex(pattern).containsMatchIn(text)
        }
        return text.contains(alias, ignoreCase = true)
    }

    private fun detectTimeRange(question: String, today: LocalDate): String {
        val fullDate = Regex("""(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})""").find(question)
        if (fullDate != null) {
            return fullDate.value.replace('/', '-').replace('.', '-') + "（明确日期，范围待确认）"
        }

        val yearMonth = Regex("""(20\d{2})年(\d{1,2})月""").find(question)
        if (yearMonth != null) {
            val year = yearMonth.groupValues[1].toInt()
            val month = yearMonth.groupValues[2].toInt().coerceIn(1, 12)
            val start = LocalDate.of(year, month, 1)
            val end = start.withDayOfMonth(start.lengthOfMonth())
            return year.toString() + "年" + month + "月（" + start + " 至 " + end + "）"
        }

        val year = Regex("""(20\d{2})年""").find(question)
        if (year != null) {
            val value = year.groupValues[1].toInt()
            return value.toString() + "年（" + value + "-01-01 至 " + value + "-12-31）"
        }
        if (question.contains("今年")) {
            return "今年（" + LocalDate.of(today.year, 1, 1) + " 至 " + today + "）"
        }

        val fixed = listOf(
            "过去24小时" to 1, "最近24小时" to 1, "近24小时" to 1,
            "最近一周" to 7, "过去一周" to 7, "近一周" to 7, "最近7天" to 7, "过去7天" to 7,
            "最近一个月" to 30, "过去一个月" to 30, "最近30天" to 30, "过去30天" to 30,
            "最近三个月" to 90, "过去三个月" to 90, "最近90天" to 90, "过去90天" to 90,
            "最近半年" to 180, "过去半年" to 180, "最近一年" to 365, "过去一年" to 365
        ).firstOrNull { question.contains(it.first) }
        if (fixed != null) return relativeRange(fixed.second, today)

        val numeric = Regex("""(?:最近|过去|近)?\s*(\d{1,3})\s*(天|日|周|星期|个月|月|年)""").find(question)
        if (numeric != null) {
            val amount = numeric.groupValues[1].toInt()
            val days = when (numeric.groupValues[2]) {
                "周", "星期" -> amount * 7
                "个月", "月" -> amount * 30
                "年" -> amount * 365
                else -> amount
            }.coerceIn(1, 3650)
            return relativeRange(days, today)
        }

        return if (listOf("近期", "最近", "目前", "当前").any { question.contains(it) }) {
            "近期／当前（具体日期范围待确认）"
        } else {
            "未指定（待确认）"
        }
    }

    private fun relativeRange(days: Int, today: LocalDate): String {
        val start = today.minusDays((days - 1).toLong())
        return "最近" + days + "天（" + start + " 至 " + today + "）"
    }

    private fun buildCoreQuestions(question: String): List<String> {
        val result = mutableListOf<String>()
        val asksWhy = listOf("为什么", "原因", "缘由", "为何", "why", "reason").any { question.contains(it, true) }
        val asksActors = listOf("参与者", "相关方", "谁参与", "背后", "组织有哪些", "actors", "participants").any { question.contains(it, true) }
        val asksActivity = listOf("活动", "行动", "正在进行", "做什么", "开展", "activity", "operation").any { question.contains(it, true) }
        val asksChange = listOf("变化", "发生", "进展", "局势", "变动", "change", "developments").any { question.contains(it, true) }

        if (asksChange) {
            result += "在指定时间范围内，发生了哪些主要变化或重要事件？"
            result += "这些变化的时间顺序和关键节点是什么？"
        }
        if (asksActivity) {
            result += "相关对象正在开展哪些可以由公开资料核实的活动或行动？"
            result += "这些活动涉及哪些时间、地点和公开参与方？"
        }
        if (asksWhy) {
            result += "相关变化或行动有哪些公开证据支持的原因和背景？"
            result += "不同参与方对原因的公开解释是否一致？"
        }
        if (asksActors) {
            result += "涉及哪些国家、组织、机构或其他公开参与方？"
            result += "各参与方的角色及其关联分别有哪些公开证据？"
        }
        if (result.isEmpty()) {
            result += "研究对象在指定主题和时间范围内有哪些重要事实与发展？"
            result += "哪些公开来源能够支持对该问题的回答？"
        }
        result += "现有公开资料中有哪些相互印证、相互矛盾或尚待查证的信息？"
        return result.distinct().take(6)
    }
}
