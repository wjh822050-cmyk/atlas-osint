package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Rates the real-world impact described in a news headline and feed summary.
 *
 * This is a conservative local heuristic. It does not infer that a threatened,
 * proposed, or planned action has already happened, and it does not measure
 * intelligence value. Uses the full article text when the feed provides it; title and summary remain the fallback. Every non-empty report receives a level, while the level remains an estimate when source details are incomplete.
 */
internal data class NewsEventRating(
    val level: Int,
    val label: String
) {
    companion object {
        fun classify(title: String, summary: String = "", content: String = ""): NewsEventRating {
            val headline = normalize(title)
            val evidence = normalize("$title $summary $content")
            if (headline.isBlank()) return rating(1)

            val incident = INCIDENT_TERMS.any(evidence::contains)
            val deaths = if (incident) extractMaximumCount(evidence, DEATH_PATTERNS) else 0
            val injured = if (incident) extractMaximumCount(evidence, INJURY_PATTERNS) else 0

            // A proposed, threatened, or merely forecast event is not treated as
            // an accomplished high-impact event.
            val hypothetical = FUTURE_OR_HYPOTHETICAL_TERMS.any(evidence::contains)
            if (hypothetical) return rating(2)

            if (deaths >= 1_000 || injured >= 1_000 ||
                CATASTROPHIC_EVENTS.any(evidence::contains)
            ) return rating(5)

            if (deaths >= 100 || injured >= 100 ||
                NATIONAL_CRISIS_EVENTS.any(evidence::contains) ||
                MAJOR_CONFLICT_EVENTS.any(evidence::contains) ||
                SEVERE_ECONOMIC_EVENTS.any(evidence::contains)
            ) return rating(4)

            if (deaths >= 10 || injured >= 100 ||
                NATIONAL_OUTCOME_EVENTS.any(evidence::contains) ||
                MAJOR_POLICY_EVENTS.any(evidence::contains) ||
                INTERNATIONAL_AGREEMENT_EVENTS.any(evidence::contains)
            ) return rating(3)

            // Small/local incidents, arrests, demonstrations, limited deployments
            // and institution-specific changes remain low-impact events.
            if (LOCAL_EVENT_TERMS.any(evidence::contains) ||
                LIMITED_ACTION_TERMS.any(evidence::contains)
            ) return rating(2)

            if (NON_CURRENT_AFFAIRS_TERMS.any(headline::contains)) return rating(1)

            // Unknown headlines are not silently labelled "minimal"; absent
            // evidence of broad consequences, use the conservative low level.
            return rating(2)
        }

        private fun extractMaximumCount(text: String, patterns: List<Regex>): Int =
            patterns.maxOfOrNull { pattern ->
                pattern.findAll(text).mapNotNull { match ->
                    match.groupValues.getOrNull(1)
                        ?.replace(",", "")
                        ?.replace("，", "")
                        ?.toIntOrNull()
                }.maxOrNull() ?: 0
            } ?: 0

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
            Regex("""(\d[\d,，]*)\s*(?:人)?\s*(?:受伤|伤|injured|wounded)"""),
            Regex("""(?:受伤人数|伤者)(?:增至|达到|为|超过|逾)?\s*(\d[\d,，]*)""")
        )
        private val INCIDENT_TERMS = listOf(
            "爆炸", "爆燃", "枪击", "袭击", "事故", "火灾", "地震", "洪水",
            "坠机", "空难", "车祸", "列车脱轨", "踩踏", "冲突",
            "explosion", "shooting", "attack", "crash", "earthquake", "flood",
            "fire", "massacre", "casualties"
        )
        private val FUTURE_OR_HYPOTHETICAL_TERMS = listOf(
            "可能", "或将", "计划", "拟", "考虑", "准备", "预计", "预期",
            "威胁", "警告称", "如果", "或许", "proposes", "plans to", "may ",
            "might ", "could ", "threatens", "warns that", "expected to"
        )
        private val CATASTROPHIC_EVENTS = listOf(
            "核战争爆发", "核打击发生", "核爆炸", "世界大战爆发",
            "国家崩溃", "国家解体", "全球金融体系崩溃",
            "nuclear war begins", "nuclear detonation", "world war breaks out",
            "state collapse", "global financial system collapse"
        )
        private val NATIONAL_CRISIS_EVENTS = listOf(
            "政变成功", "军方夺取政权", "政府垮台", "国家元首被推翻",
            "全国进入紧急状态", "全国性金融危机", "主权债务违约",
            "成功政变", "government collapses", "successful coup",
            "national emergency declared", "sovereign default",
            "nationwide financial crisis"
        )
        private val MAJOR_CONFLICT_EVENTS = listOf(
            "全面战争爆发", "大规模武装冲突爆发", "全面入侵", "发动全面战争",
            "跨境军事入侵", "full-scale war begins", "large-scale armed conflict",
            "full-scale invasion", "launches a full-scale war"
        )
        private val SEVERE_ECONOMIC_EVENTS = listOf(
            "金融体系崩溃", "货币崩溃", "恶性通货膨胀", "全国经济崩溃",
            "financial system collapses", "currency collapse", "hyperinflation",
            "economic collapse"
        )
        private val NATIONAL_OUTCOME_EVENTS = listOf(
            "全国大选结果", "总统选举结果", "议会选举结果", "国会选举结果",
            "全国选举结果", "national election results", "parliamentary election results"
        )
        private val MAJOR_POLICY_EVENTS = listOf(
            "正式实施全国性政策", "全国性政策生效", "央行宣布下调基准利率",
            "央行宣布上调基准利率", "中央银行下调基准利率",
            "中央银行上调基准利率", "国会通过法案", "议会通过法案",
            "政府正式实施", "政策正式生效", "central bank cuts its benchmark rate",
            "central bank raises its benchmark rate", "parliament passes the bill",
            "government implements the policy"
        )
        private val INTERNATIONAL_AGREEMENT_EVENTS = listOf(
            "两国签署停火协议", "两国政府签署停火协议", "双方签署停火协议", "签署和平协议",
            "两国签署条约", "多国达成协议", "ceasefire agreement signed",
            "peace agreement signed", "treaty signed by"
        )
        private val LOCAL_EVENT_TERMS = listOf(
            "警方逮捕", "当地警方", "多人被捕", "被捕", "拘留", "示威", "抗议",
            "小型事故", "局部停电", "研究中心关闭", "撤销研究中心",
            "大学关闭研究中心", "police arrest", "detained", "local protest",
            "small accident", "localized power outage"
        )
        private val LIMITED_ACTION_TERMS = listOf(
            "扩大边境军事部署", "边境军事部署", "军事部署", "部队调动",
            "启动调查", "展开调查", "法院阻止", "法官阻止",
            "military deployment", "troop movement", "launches investigation",
            "court blocks", "judge blocks"
        )
        private val NON_CURRENT_AFFAIRS_TERMS = listOf(
            "新款手机", "新款智能手机", "新品发布", "电影上映", "电视剧开播",
            "明星恋情", "演唱会", "球赛结果", "冠军诞生", "时尚周", "食谱",
            "new smartphone", "product launch", "movie release", "celebrity",
            "concert", "match result", "fashion week", "recipe"
        )
    }
}
