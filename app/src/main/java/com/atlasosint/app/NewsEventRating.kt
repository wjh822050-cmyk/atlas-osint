package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Assigns a concise event-significance label to each headline.
 *
 * This is a deterministic, on-device heuristic based on the headline and feed
 * summary. It is not an intelligence-community assessment, a source-credibility
 * score, or a judgment about a political actor. When evidence is limited, it
 * deliberately avoids assigning a high level.
 */
internal data class NewsEventRating(
    val level: Int,
    val label: String
) {
    companion object {
        fun classify(title: String, summary: String = ""): NewsEventRating {
            val headline = normalize(title)
            val context = normalize("$title $summary")
            if (headline.isBlank()) return rating(1)

            val isIncidentHeadline = INCIDENT_TERMS.any(headline::contains)
            val deaths = if (isIncidentHeadline) extractMaximumCount(context, DEATH_PATTERNS) else 0
            val injured = if (isIncidentHeadline) extractMaximumCount(context, INJURY_PATTERNS) else 0

            if (deaths >= 10 || injured >= 1_000 || CRITICAL_TERMS.any(headline::contains)) {
                return rating(5)
            }

            if (deaths >= 1 || injured >= 100 || HIGH_TERMS.any(headline::contains)) {
                return rating(4)
            }

            if (isMajorInstitutionalOrNationalEvent(headline)) return rating(3)
            if (LOW_TERMS.any(headline::contains)) return rating(2)
            return rating(1)
        }

        private fun isMajorInstitutionalOrNationalEvent(headline: String): Boolean {
            val election = ELECTION_TERMS.any(headline::contains)
            val courtAction = COURT_TERMS.any(headline::contains) &&
                (GOVERNMENT_TERMS.any(headline::contains) || headline.contains("总统") ||
                    headline.contains("首相") || headline.contains("总理"))
            val institutionalChange = INSTITUTION_TERMS.any(headline::contains) &&
                CHANGE_TERMS.any(headline::contains)
            val nationalPolicy = POLICY_TERMS.any(headline::contains) &&
                GOVERNMENT_TERMS.any(headline::contains)
            return election || courtAction || institutionalChange || nationalPolicy
        }

        private fun extractMaximumCount(text: String, patterns: List<Regex>): Int =
            patterns.maxOfOrNull { pattern ->
                pattern.findAll(text).mapNotNull { match ->
                    match.groupValues.getOrNull(1)?.replace(",", "")?.replace("，", "")?.toIntOrNull()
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
            "爆炸", "爆燃", "枪击", "袭击", "恐怖袭击", "事故", "火灾", "地震",
            "洪水", "坠机", "空难", "车祸", "列车脱轨", "踩踏", "冲突",
            "explosion", "shooting", "attack", "crash", "earthquake", "flood",
            "fire", "massacre", "casualties"
        )
        private val CRITICAL_TERMS = listOf(
            "大规模恐怖袭击", "核攻击", "核打击", "核爆炸", "全国紧急状态",
            "战争爆发", "全面入侵", "大规模伤亡", "mass casualty", "nuclear attack",
            "nuclear strike", "war breaks out", "full-scale invasion"
        )
        private val HIGH_TERMS = listOf(
            "大规模枪击", "清真寺枪击", "校园枪击", "恐怖袭击", "刺杀", "暗杀",
            "政变", "总统病危", "总统病情严重", "总统重病住院", "国家元首病危",
            "国家元首病情严重", "总统住院病情严重", "首相病危", "总理病危",
            "炸药厂爆炸", "军火库爆炸", "化工厂重大爆炸", "军事基地遭袭",
            "大规模爆炸", "军队交火", "armed coup", "assassination",
            "terrorist attack", "mass shooting", "president critically ill",
            "head of state critically ill", "military base attacked"
        )
        private val ELECTION_TERMS = listOf(
            "选举结果", "决选结果", "决选", "大选结果", "国会选举", "议会选举",
            "election results", "runoff election"
        )
        private val COURT_TERMS = listOf(
            "法院阻止", "法官阻止", "法院裁定", "法院判决", "法庭裁决",
            "judge blocks", "court blocks", "court ruling"
        )
        private val GOVERNMENT_TERMS = listOf(
            "总统", "政府", "联邦", "国会", "议会", "行政部门", "国家政策",
            "president", "government", "federal", "congress", "parliament"
        )
        private val INSTITUTION_TERMS = listOf(
            "大学", "高校", "研究中心", "研究机构", "国家研究院",
            "university", "research center", "research institute"
        )
        private val CHANGE_TERMS = listOf(
            "撤销", "撤并", "关闭", "解散", "取缔", "取消", "重组",
            "abolishes", "closes", "dissolves", "shuts down", "reorganizes"
        )
        private val POLICY_TERMS = listOf(
            "政策", "行政命令", "制裁", "外交协议", "国防战略",
            "policy", "executive order", "sanctions", "defense strategy"
        )
        private val LOW_TERMS = listOf(
            "警方逮捕", "多人被捕", "被捕", "拘留", "示威", "抗议",
            "小型事故", "局部停电", "公司发布", "新品发布", "业绩公布",
            "police arrest", "detained", "protest", "product launch"
        )
    }
}
