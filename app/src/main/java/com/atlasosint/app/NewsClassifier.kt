package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * High-precision, deterministic topic classifier.
 *
 * Categories are canonical concepts, not phrases copied from an article.
 * A topic can only be selected from the maintained concept catalogue and must
 * have direct headline evidence. Summary/body text can corroborate a headline
 * match, but incidental mentions can never create a category.
 */
internal object NewsClassifier {
    private data class Topic(val canonical: String, val aliases: List<String>)

    private val topics = listOf(
        Topic("人工智能技术", listOf("人工智能技术", "人工智能", "生成式人工智能", "大型语言模型", "机器学习", "深度学习", "ai technology", "artificial intelligence", "large language model", "machine learning")),
        Topic("半导体产业", listOf("半导体产业", "半导体", "芯片制造", "芯片产业", "先进制程", "semiconductor industry", "semiconductor", "chip manufacturing")),
        Topic("网络安全事件", listOf("网络安全事件", "网络攻击", "数据泄露", "勒索软件攻击", "软件漏洞", "cyberattack", "data breach", "ransomware attack")),
        Topic("量子计算技术", listOf("量子计算技术", "量子计算", "quantum computing")),
        Topic("航天与卫星技术", listOf("航天与卫星技术", "卫星发射", "卫星技术", "载人航天", "太空探索", "space launch", "satellite technology", "space exploration")),
        Topic("美国总统选举", listOf("美国总统选举", "美国大选", "美国总统候选人", "美国选举结果", "us presidential election", "u.s. presidential election")),
        Topic("选举与投票", listOf("议会选举", "国会选举", "地方选举", "选举结果", "投票结果", "选举投票", "parliamentary election", "election results", "voting results")),
        Topic("政府组阁与改组", listOf("政府组阁", "政府改组", "内阁改组", "内阁重组", "组建新政府", "cabinet reshuffle", "form a government")),
        Topic("北极航道管理协定", listOf("北极航道管理协定", "北极航道协定", "arctic shipping agreement")),
        Topic("国际刑事司法", listOf("国际刑事法院", "国际刑事调查", "战争罪审判", "反人类罪审判", "国际逮捕令", "international criminal court", "war crimes trial")),
        Topic("最高法院裁决", listOf("最高法院裁决", "最高法院判决", "最高法院", "宪法法院裁决", "最高法院 ruling", "supreme court ruling", "constitutional court ruling")),
        Topic("央行利率政策", listOf("央行利率政策", "央行利率决定", "利率决定", "基准利率调整", "基准利率", "加息决定", "降息决定", "central bank rate decision", "interest rate decision")),
        Topic("通货膨胀", listOf("通货膨胀", "消费者物价指数", "物价上涨", "通胀率", "inflation", "consumer price index")),
        Topic("股市与证券市场", listOf("股市", "股票市场", "证券市场", "股指", "stock market", "securities market", "stock index")),
        Topic("国际贸易与关税", listOf("国际贸易", "贸易关税", "进口关税", "出口关税", "贸易协定", "贸易争端", "international trade", "import tariffs", "trade agreement", "trade dispute")),
        Topic("能源供应与安全", listOf("能源供应", "能源安全", "石油供应", "天然气供应", "能源危机", "energy supply", "energy security", "oil supply", "gas supply")),
        Topic("气候变化", listOf("气候变化", "全球变暖", "温室气体排放", "海平面上升", "climate change", "global warming", "greenhouse gas emissions")),
        Topic("环境污染", listOf("环境污染", "空气污染", "水污染", "塑料污染", "soil pollution", "air pollution", "water pollution", "plastic pollution")),
        Topic("生物多样性保护", listOf("生物多样性", "濒危物种保护", "野生动物保护", "biodiversity", "endangered species", "wildlife conservation")),
        Topic("传染病疫情", listOf("传染病疫情", "病毒传播", "疫情暴发", "流感疫情", "新冠疫情", "infectious disease outbreak", "virus transmission", "epidemic outbreak")),
        Topic("疫苗研发与接种", listOf("疫苗研发", "疫苗接种", "疫苗临床试验", "vaccine development", "vaccination", "vaccine trial")),
        Topic("医疗体系改革", listOf("医疗体系改革", "医疗改革", "医疗保险改革", "healthcare reform", "health system reform")),
        Topic("地震灾害", listOf("地震灾害", "强烈地震", "地震", "earthquake")),
        Topic("洪水灾害", listOf("洪水灾害", "严重洪灾", "洪水", "flood disaster", "flooding")),
        Topic("航空事故", listOf("航空事故", "飞机失事", "客机坠毁", "plane crash", "aviation accident")),
        Topic("森林火灾", listOf("森林火灾", "山林大火", "wildfire", "forest fire")),
        Topic("移民与难民政策", listOf("移民政策", "难民安置", "难民政策", "移民法案", "immigration policy", "refugee policy")),
        Topic("住房与生活成本", listOf("住房危机", "住房成本", "生活成本", "房租上涨", "housing crisis", "cost of living", "rising rents")),
        Topic("劳工权益与罢工", listOf("劳工权益", "工人罢工", "全国性罢工", "工会谈判", "labor rights", "workers' strike", "trade union")),
        Topic("教育改革", listOf("教育改革", "教育制度改革", "学校课程改革", "education reform", "curriculum reform")),
        Topic("奥林匹克运动会", listOf("奥林匹克运动会", "奥运会", "冬季奥运会", "olympic games", "winter olympics")),
        Topic("世界杯赛事", listOf("世界杯赛事", "世界杯决赛", "世界杯预选赛", "world cup final", "world cup qualifiers")),
        Topic("宗教自由与迫害", listOf("宗教自由", "宗教迫害", "宗教团体遭迫害", "religious freedom", "religious persecution")),
        Topic("六四事件", listOf("六四事件", "六四天安门事件", "八九民运", "天安门镇压", "1989年天安门")),
        Topic("文化大革命", listOf("文化大革命", "文革历史", "cultural revolution")),
        Topic("南京大屠杀", listOf("南京大屠杀", "南京事件历史", "nanjing massacre"))
    )

    private data class Evidence(
        val topic: Topic,
        val headlineScore: Int,
        val summaryHits: Int,
        val bodyHits: Int
    )

    fun classifyArticle(
        title: String,
        summary: String,
        knownCategories: Collection<String>,
        content: String = ""
    ): List<String> {
        if (title.isBlank()) return emptyList()

        val headline = normalize(title)
        val summaryText = normalize(summary)
        val bodyText = normalize(content.take(MAX_BODY_CHARS))

        val evidence = topics.mapNotNull { topic ->
            val aliases = topic.aliases.map(::normalize).distinct()
            val headlineMatches = aliases.filter { alias ->
                alias.length >= MIN_ALIAS_LENGTH && containsPhrase(headline, alias)
            }
            if (headlineMatches.isEmpty()) return@mapNotNull null

            // Prefer the most specific phrase; overlapping shorter aliases do not
            // inflate the score. This keeps broad fragments from winning by count.
            val strongest = headlineMatches.maxOf { it.length }
            val summaryHits = aliases.count { it.length >= MIN_ALIAS_LENGTH && containsPhrase(summaryText, it) }
            val bodyHits = aliases.count { it.length >= MIN_ALIAS_LENGTH && containsPhrase(bodyText, it) }
            Evidence(topic, strongest * 3 + headlineMatches.size, summaryHits, bodyHits)
        }.sortedWith(
            compareByDescending<Evidence> { it.headlineScore }
                .thenByDescending { it.summaryHits }
                .thenByDescending { it.bodyHits }
                .thenBy { it.topic.canonical }
        )

        if (evidence.isEmpty()) return emptyList()

        val best = evidence.first()
        val runnerUp = evidence.getOrNull(1)

        // When the headline independently names two unrelated topics, do not
        // guess which one is primary merely because one phrase is longer.
        if (runnerUp != null && best.headlineScore - runnerUp.headlineScore < AMBIGUITY_MARGIN) {
            return emptyList()
        }

        // A summary/body mention is corroboration only. It cannot promote a
        // topic absent from the headline into the category.
        val canonical = "主题：${best.topic.canonical}"
        val existing = knownCategories.firstOrNull { normalizeCategory(it) == normalizeCategory(canonical) }
        return listOf(existing ?: canonical)
    }

    private fun containsPhrase(text: String, phrase: String): Boolean {
        if (text.isBlank() || phrase.isBlank()) return false
        if (phrase.any { it in '\u4E00'..'\u9FFF' }) return text.contains(phrase)
        val escaped = Regex.escape(phrase)
        return Regex("(?<![a-z0-9])$escaped(?![a-z0-9])").containsMatchIn(text)
    }

    private fun normalizeCategory(value: String): String =
        normalize(value.removePrefix("主题：").removePrefix("主题:"))

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\t\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private const val MIN_ALIAS_LENGTH = 3
    private const val AMBIGUITY_MARGIN = 4
    private const val MAX_BODY_CHARS = 100_000
}
