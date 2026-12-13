package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Estimates the significance of a reported event from its headline and feed summary.
 *
 * This is a transparent local heuristic, not a formal intelligence-community assessment.
 * Missing a narrow keyword must not automatically make a real-world news event "极低".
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

            val incident = INCIDENT_TERMS.any(headline::contains)
            val deaths = if (incident) extractMaximumCount(context, DEATH_PATTERNS) else 0
            val injured = if (incident) extractMaximumCount(context, INJURY_PATTERNS) else 0

            if (deaths >= 10 || injured >= 1_000 || CRITICAL_TERMS.any(context::contains)) {
                return rating(5)
            }
            if (deaths >= 1 || injured >= 100 || HIGH_TERMS.any(context::contains)) {
                return rating(4)
            }

            val strategicDomain = STRATEGIC_DOMAIN_TERMS.any(context::contains)
            val consequentialAction = CONSEQUENCE_TERMS.any(context::contains)
            val stateActor = STATE_ACTOR_TERMS.any(context::contains)

            // Strategic subject + consequential action is meaningful even when the
            // headline uses unfamiliar wording and does not match a narrow phrase.
            if (strategicDomain && consequentialAction && (stateActor || headline.length > 12)) {
                return rating(3)
            }
            if (isMajorInstitutionalOrNationalEvent(context)) return rating(3)

            // Reserve 极低 for clearly non-current-affairs material. An unmatched,
            // non-empty news headline defaults to 低 rather than being discarded.
            if (NON_INTELLIGENCE_TERMS.any(headline::contains) &&
                !strategicDomain && !stateActor) return rating(1)

            if (LOW_TERMS.any(context::contains)) return rating(2)
            return rating(2)
        }

        private fun isMajorInstitutionalOrNationalEvent(text: String): Boolean {
            val election = ELECTION_TERMS.any(text::contains)
            val courtAction = COURT_TERMS.any(text::contains) &&
                (GOVERNMENT_TERMS.any(text::contains) || LEADERSHIP_TERMS.any(text::contains))
            val institutionalChange = INSTITUTION_TERMS.any(text::contains) &&
                CHANGE_TERMS.any(text::contains)
            val nationalPolicy = POLICY_TERMS.any(text::contains) &&
                (GOVERNMENT_TERMS.any(text::contains) || STATE_ACTOR_TERMS.any(text::contains))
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
            "核攻击", "核打击", "核爆炸", "核战争", "全国紧急状态",
            "战争爆发", "全面入侵", "大规模伤亡", "mass casualty",
            "nuclear attack", "nuclear strike", "nuclear war", "war breaks out",
            "full-scale invasion"
        )
        private val HIGH_TERMS = listOf(
            "大规模枪击", "恐怖袭击", "刺杀", "暗杀", "政变", "总统病危",
            "总统病情严重", "国家元首病危", "首相病危", "总理病危",
            "军事基地遭袭", "军队交火", "军事动员", "全面制裁",
            "assassination", "terrorist attack", "mass shooting", "armed coup",
            "military mobilization", "military base attacked",
            "president critically ill", "head of state critically ill"
        )
        private val STRATEGIC_DOMAIN_TERMS = listOf(
            "军事", "军队", "国防", "武装部队", "边境", "领土", "安全局势",
            "外交", "国际关系", "地缘政治", "制裁", "关税", "贸易战",
            "政府", "总统", "总理", "首相", "内阁", "国会", "议会",
            "央行", "中央银行", "利率", "主权债务", "能源供应", "石油",
            "天然气", "核能", "关键矿产", "半导体", "人工智能监管",
            "情报机构", "网络攻击", "关键基础设施", "公共卫生",
            "military", "armed forces", "defense", "border", "territory",
            "security", "diplomacy", "geopolitical", "sanctions", "tariffs",
            "trade war", "government", "president", "prime minister",
            "cabinet", "parliament", "central bank", "interest rate",
            "sovereign debt", "energy supply", "oil", "gas", "nuclear",
            "critical minerals", "semiconductor", "intelligence agency",
            "cyberattack", "critical infrastructure", "public health"
        )
        private val CONSEQUENCE_TERMS = listOf(
            "宣布", "通过", "批准", "否决", "签署", "生效", "实施", "撤销",
            "部署", "调动", "撤军", "升级", "扩大", "暂停", "中止", "退出",
            "制裁", "谈判", "协议", "条约", "改革", "重组", "解散", "辞职",
            "下台", "罢免", "接管", "国有化", "违约", "降息", "加息", "下调", "上调",
            "封锁", "关闭", "启动调查", "调查", "发动", "占领", "承认",
            "announces", "approves", "passes", "signs", "implements",
            "deploys", "mobilizes", "withdraws", "escalates", "suspends",
            "sanctions", "negotiates", "agreement", "treaty", "reforms",
            "dissolves", "resigns", "dismisses", "takes control",
            "nationalizes", "defaults", "cuts rates", "raises rates",
            "blockade", "launches investigation", "invades", "recognizes"
        )
        private val STATE_ACTOR_TERMS = listOf(
            "政府", "总统", "总理", "首相", "国会", "议会", "军方", "军队",
            "央行", "外交部", "国防部", "法院", "最高法院", "国家安全委员会",
            "government", "president", "prime minister", "parliament",
            "military", "central bank", "foreign ministry", "defense ministry",
            "supreme court", "national security council"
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
        private val LEADERSHIP_TERMS = listOf("总统", "总理", "首相", "国家元首", "prime minister", "head of state")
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
            "小型事故", "局部停电", "police arrest", "detained", "protest"
        )
        private val NON_INTELLIGENCE_TERMS = listOf(
            "新款手机", "新款智能手机", "新品发布", "电影上映", "电视剧开播", "明星恋情",
            "演唱会", "球赛结果", "冠军诞生", "时尚周", "食谱",
            "new smartphone", "product launch", "movie release", "celebrity",
            "concert", "match result", "fashion week", "recipe"
        )
    }
}
