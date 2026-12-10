package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Lightweight deterministic multi-label news classifier.
 *
 * It uses title, RSS summary and (when supplied) the RSS-provided body.
 * No model, network call, or generated keyword category is used.
 */
internal object NewsClassifier {
    private data class Rule(val category: String, val phrases: List<String>)

    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史争议事件", "历史",
        "环境与气候", "健康与医学", "教育、文化与体育",
        "能源与资源", "灾害与事故", "宗教与社会", "其他公共议题"
    )

    private val rules = listOf(
        Rule("历史争议事件", listOf(
            "六四事件", "六四天安门", "六四屠杀", "八九民运", "天安门镇压",
            "1989年天安门", "文化大革命", "南京大屠杀", "历史真相争议"
        )),
        Rule("司法", listOf(
            "国际刑事法院", "国际法院", "逮捕令", "战争罪", "反人类罪",
            "司法调查", "刑事调查", "检察官", "法院判决", "法庭裁决",
            "最高法院", "宪法法院", "起诉", "审判", "判决", "量刑",
            "无罪释放", "有罪判决", "法律诉讼", "war crime", "arrest warrant",
            "prosecutor", "court ruling", "supreme court", "trial", "sentenced"
        )),
        Rule("军事与安全", listOf(
            "军事部署", "军事演习", "国防预算", "武器装备", "军火交易",
            "导弹试射", "导弹袭击", "空袭", "地面进攻", "武装冲突",
            "军事行动", "军队进驻", "军事基地", "军舰", "战机", "无人机袭击",
            "防空系统", "核武器", "核威慑", "国防部", "军方", "入侵", "侵略",
            "战争", "战事", "战场", "攻势", "军队", "防务", "国防",
            "military", "defense ministry", "airstrike", "missile strike",
            "armed forces", "invasion", "warship", "fighter jet"
        )),
        Rule("政治", listOf(
            "总统选举", "总统大选", "议会选举", "国会选举", "地方选举",
            "总统候选人", "总理人选", "政府改组", "内阁改组", "政策文件",
            "政策文稿", "政策声明", "行政命令", "执政党", "反对党",
            "政治改革", "政治危机", "竞选活动", "选举结果", "投票结果",
            "白宫", "总统", "总理", "首相", "政党", "选举",
            "大选", "议会", "国会", "内阁", "执政", "政治", "议员",
            "president", "prime minister", "election", "parliament",
            "congress", "cabinet", "political party", "government policy"
        )),
        Rule("国际关系", listOf(
            "外交关系", "双边关系", "多边谈判", "外交谈判", "外交部长",
            "外交部", "外交官", "大使", "峰会", "联合国安理会",
            "北约", "欧盟", "东盟", "七国集团", "二十国集团",
            "国际制裁", "外交政策", "国际联盟", "战略伙伴关系",
            "地区安全", "印太", "亚太", "盟友", "外交", "制裁",
            "foreign minister", "diplomatic", "bilateral relations",
            "summit", "un security council", "nato", "european union",
            "asean", "sanctions", "indo-pacific"
        )),
        Rule("经济与金融", listOf(
            "国内生产总值", "经济增长", "经济衰退", "通货膨胀", "消费者物价",
            "央行利率", "利率决定", "货币政策", "财政预算", "政府债务",
            "失业率", "就业数据", "股市", "股票市场", "证券交易所",
            "金融市场", "银行业", "房地产市场", "房价", "贸易逆差",
            "贸易顺差", "关税", "出口", "进口", "供应链", "经济",
            "金融", "通胀", "利率", "央行", "股价", "贸易", "就业",
            "economy", "inflation", "interest rate", "central bank",
            "stock market", "tariff", "trade deficit", "unemployment",
            "gross domestic product", "gdp"
        )),
        Rule("科技与产业", listOf(
            "人工智能", "生成式人工智能", "机器学习", "大型语言模型",
            "半导体", "芯片制造", "芯片出口管制", "量子计算", "网络安全",
            "数据泄露", "数据隐私", "软件漏洞", "科技公司", "技术突破",
            "科学研究", "科研", "机器人", "自动驾驶", "航天技术",
            "卫星技术", "科技", "芯片", "技术", "软件", "technology",
            "artificial intelligence", "machine learning", "semiconductor",
            "quantum computing", "cybersecurity", "data breach", "robotics"
        )),
        Rule("社会与民生", listOf(
            "社会保障", "公共服务", "生活成本", "住房危机", "人口老龄化",
            "人口普查", "劳工权益", "工会", "罢工", "示威", "抗议活动",
            "社会运动", "移民政策", "难民安置", "公共交通", "教育公平",
            "贫困", "失业", "住房", "移民", "难民", "民众", "社区",
            "protest", "demonstration", "immigration", "refugees",
            "cost of living", "labor rights", "housing crisis"
        )),
        Rule("环境与气候", listOf(
            "气候变化", "全球变暖", "温室气体", "碳排放", "碳中和",
            "极端天气", "森林砍伐", "生物多样性", "海平面上升",
            "环境污染", "空气污染", "水污染", "生态保护", "可再生能源",
            "气候", "环境", "污染", "生态", "climate change",
            "global warming", "greenhouse gas", "carbon emissions",
            "biodiversity", "air pollution", "renewable energy"
        )),
        Rule("健康与医学", listOf(
            "公共卫生", "传染病", "新冠疫情", "流感疫情", "病毒传播",
            "疫苗接种", "临床试验", "医疗改革", "医疗系统", "医院",
            "患者", "药物", "疫苗", "疾病", "疫情", "病毒", "健康",
            "pandemic", "epidemic", "virus", "vaccine", "clinical trial",
            "public health", "hospital", "disease", "medical"
        )),
        Rule("教育、文化与体育", listOf(
            "高等教育", "教育改革", "大学", "学校", "学生", "教师",
            "课程", "学术", "博物馆", "文化遗产", "文学", "电影",
            "音乐", "艺术", "奥运会", "世界杯", "足球", "篮球",
            "体育赛事", "运动员", "教育", "文化", "体育", "education",
            "university", "school", "museum", "cultural heritage",
            "olympics", "world cup", "football", "basketball", "sports"
        )),
        Rule("能源与资源", listOf(
            "石油价格", "天然气", "液化天然气", "能源供应", "能源安全",
            "核电站", "核能", "太阳能", "风力发电", "电力供应",
            "稀土", "矿产资源", "能源", "石油", "天然气", "煤炭",
            "oil prices", "natural gas", "energy security", "nuclear power",
            "solar power", "wind power", "rare earth"
        )),
        Rule("灾害与事故", listOf(
            "地震", "海啸", "洪水", "山体滑坡", "火山喷发", "台风",
            "飓风", "龙卷风", "森林大火", "重大火灾", "交通事故",
            "航空事故", "列车脱轨", "船只沉没", "灾害", "事故",
            "earthquake", "tsunami", "flood", "landslide", "volcanic eruption",
            "hurricane", "wildfire", "plane crash", "train derailment"
        )),
        Rule("宗教与社会", listOf(
            "宗教自由", "宗教团体", "宗教冲突", "宗教迫害",
            "宗教领袖", "教会", "清真寺", "佛教", "基督教",
            "伊斯兰教", "犹太教", "宗教", "religious freedom",
            "religious group", "church", "mosque", "buddhism",
            "christianity", "islam", "judaism"
        )),
        Rule("历史", listOf(
            "历史档案", "历史研究", "历史学家", "二战", "第二次世界大战",
            "冷战", "殖民历史", "历史事件", "历史", "史料",
            "world war ii", "second world war", "cold war", "colonial history"
        ))
    )

    fun classifyArticle(
        title: String,
        summary: String,
        knownCategories: Collection<String>,
        content: String = ""
    ): List<String> {
        val normalizedTitle = normalize(title)
        val normalizedSummary = normalize(summary)
        val normalizedBody = normalize(content.take(MAX_BODY_CHARS))
        val combined = listOf(normalizedTitle, normalizedSummary, normalizedBody)
            .filter { it.isNotBlank() }.joinToString(" ")

        val scores = linkedMapOf<String, Int>()
        rules.forEach { rule ->
            var score = 0
            rule.phrases.distinct().forEach { phrase ->
                val keyword = normalize(phrase)
                if (keyword.isBlank()) return@forEach
                if (normalizedTitle.contains(keyword)) score += titleWeight(keyword)
                if (normalizedSummary.contains(keyword)) score += SUMMARY_WEIGHT
                if (normalizedBody.contains(keyword)) score += BODY_WEIGHT
            }
            if (score > 0) scores[rule.category] = score
        }

        // Preserve established topic categories only on a meaningful phrase match,
        // not merely because an article mentions a category name in passing.
        val establishedTopics = knownCategories
            .filterNot { it in categoryOrder }
            .filter { it.length in 3..24 }
            .filter { topic ->
                val phrase = normalize(topic)
                phrase.isNotBlank() && normalizedTitle.contains(phrase) &&
                    countOccurrences(combined, phrase) >= 1
            }
        establishedTopics.forEach { scores[it] = maxOf(scores[it] ?: 0, 5) }

        if (scores["历史争议事件"] != null) scores.remove("历史")
        if (scores.isEmpty()) return listOf(extractNewTopic(normalizedTitle) ?: "其他公共议题")

        val maxScore = scores.values.maxOrNull() ?: return listOf("其他公共议题")
        val threshold = maxOf(MIN_CATEGORY_SCORE, (maxScore * RELATIVE_SCORE_THRESHOLD).toInt())
        val selected = scores.entries
            .filter { it.value >= threshold }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { categoryOrder.indexOf(it.key).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                .thenBy { it.key })
            .map { it.key }

        return selected.ifEmpty { listOf(scores.maxByOrNull { it.value }!!.key) }
    }

    /**
     * Create a durable topic category only when the headline contains a clear,
     * named subject ending in a recognizable event/document/topic noun.
     * This avoids the old behavior of slicing arbitrary words from every headline.
     */
    private fun extractNewTopic(title: String): String? {
        val suffixes = listOf(
            "事件", "危机", "争端", "冲突", "协议", "协定", "条约", "法案", "政策",
            "计划", "倡议", "项目", "技术", "疾病", "病毒", "灾害", "行动",
            "调查", "丑闻", "事故", "运动", "抗议", "谈判", "选举", "会议",
            "改革", "禁令", "制裁", "袭击", "峰会", "争议", "纠纷", "公投",
            "条例", "法规"
        )
        val suffixPattern = suffixes.joinToString("|") { Regex.escape(it) }
        val match = Regex("""([\p{IsHan}A-Za-z0-9·]{2,14}(?:$suffixPattern))""")
            .find(title) ?: return null
        var topic = match.groupValues[1]
            .replace(Regex("""^(宣布|推出|通过|发生|出现|针对|有关|关于|将|对|签署|批准)"""), "")
            .trim()
        val generic = setOf(
            "政策", "计划", "行动", "事件", "协议", "项目", "技术",
            "调查", "会议", "改革", "争议", "纠纷", "事故", "危机"
        )
        if (topic.length !in 4..16 || topic in generic) return null
        return topic
    }

    private fun titleWeight(keyword: String): Int =
        if (keyword.length <= 2) 2 else TITLE_WEIGHT

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[	
]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun countOccurrences(text: String, phrase: String): Int {
        var count = 0
        var from = 0
        while (true) {
            val index = text.indexOf(phrase, from)
            if (index < 0) return count
            count++
            from = index + phrase.length
        }
    }

    private const val TITLE_WEIGHT = 5
    private const val SUMMARY_WEIGHT = 2
    private const val BODY_WEIGHT = 1
    private const val MIN_CATEGORY_SCORE = 3
    private const val RELATIVE_SCORE_THRESHOLD = 0.45
    private const val MAX_BODY_CHARS = 4_000
}
