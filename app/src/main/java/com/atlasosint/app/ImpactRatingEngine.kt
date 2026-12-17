package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.math.roundToInt

/**
 * Fully local, sample-calibrated impact rating.
 *
 * The reference headlines and their human-assigned levels are the only rating
 * calibration data. Every article is scored independently against the complete
 * reference set using its own title, summary and available body text.
 *
 * This is lexical similarity, not semantic reasoning. As the user supplies more
 * reviewed examples, append them to REFERENCES; never add topic-specific rules
 * or hard-coded production answers for individual incoming articles.
 */
internal object ImpactRatingEngine {
    internal data class Reference(val title: String, val level: Int, val reviewed: Boolean = true)

    // The first 21 are user-reviewed calibration examples. The next 25 are
    // newly collected candidates with provisional levels; they remain inactive
    // until the user reviews them, so unconfirmed labels cannot distort ratings.
    internal val REFERENCES = listOf(
        Reference("欧盟推进乌克兰入盟谈判", 4),
        Reference("英伟达暂停向中国交付多款AI芯片", 4),
        Reference("联合国安理会第11次投票仍未选出新任秘书长", 3),
        Reference("中国加强社保缴费监管、可能挤压居民消费", 4),
        Reference("澳大利亚 Woolworths 遭遇网络攻击", 4),
        Reference("巴西、加拿大、墨西哥建立三方合作机制", 5),
        Reference("联合国维和人员在叙利亚南部遇袭身亡", 4),
        Reference("俄罗斯与乌克兰互换战俘", 4),
        Reference("古巴宣布特赦709名囚犯", 5),
        Reference("美国考虑对伊朗采取进一步军事行动", 5),
        Reference("俄罗斯袭击乌克兰东南部，造成多人伤亡", 4),
        Reference("欧盟推进新的对俄制裁措施", 5),
        Reference("意大利禁止13岁以下儿童注册社交媒体账号", 5),
        Reference("特朗普称与习近平会谈时很少讨论台湾问题", 4),
        Reference("法国最高法院驳回玛丽娜·勒庞的宪法申诉", 4),
        Reference("美司法部紧急通报系统遭袭，AI骇客利用微软漏洞入侵", 4),
        Reference("北京对“习特会”高度评价，但现实情况更为复杂", 4),
        Reference("Jamestown 小镇宣布举办年度圣诞庆祝活动", 1),
        Reference("BBC新收费每户每年150英镑，为何难以说服英国民众？", 2),
        Reference("吉林高官邱江落马 系前云南书记王宁大秘", 4),
        Reference("芯片入华预警失察与监管松懈令卢特尼克备受审视", 4),
        Reference("美国多个社区启动节日庆祝活动", 1, reviewed = false),
        Reference("犹他州Helper市议会表彰图书馆支持者", 1, reviewed = false),
        Reference("明尼苏达州Jackson举办节日手工艺品市场", 1, reviewed = false),
        Reference("田纳西州Rocky Top举办圣诞游行", 1, reviewed = false),
        Reference("诺克斯维尔市举办年度灯光庆祝活动", 1, reviewed = false),
        Reference("美国萨凡纳市供水管道破裂，约200处房产受影响", 2, reviewed = false),
        Reference("马萨诸塞州Southborough安排临时供水中断", 2, reviewed = false),
        Reference("亚马逊Zoox召回332辆自动驾驶出租车", 2, reviewed = false),
        Reference("美国食品安全监管机构发布产品召回信息", 2, reviewed = false),
        Reference("萨凡纳Ardsley Park地区持续出现供水管道问题", 2, reviewed = false),
        Reference("意大利计划向金融行业额外征收5.55亿欧元", 3, reviewed = false),
        Reference("德国极右翼AfD推动萨克森州拆除公共广播体系", 3, reviewed = false),
        Reference("法国总理尝试绕过议会投票推进预算", 3, reviewed = false),
        Reference("希腊工人举行全国性罢工，要求提高工资和改善公共服务", 3, reviewed = false),
        Reference("德国将增加对欧盟预算的财政贡献", 3, reviewed = false),
        Reference("英国称俄罗斯几乎可以确定参与能源领域网络攻击", 4, reviewed = false),
        Reference("美国多个州失业保险网站遭疑似网络攻击，至少8州报告系统问题", 4, reviewed = false),
        Reference("黑客侵入美国空军Cloud One计算平台", 4, reviewed = false),
        Reference("微软紧急修复遭到实际利用的严重安全漏洞", 4, reviewed = false),
        Reference("以色列袭击导致联合国驻叙利亚维和人员死亡", 4, reviewed = false),
        Reference("伊朗战争将全球石油市场推入数十年来最严重危机之一", 5, reviewed = false),
        Reference("伊朗战争导致全球油气运输成本飙升", 5, reviewed = false),
        Reference("霍尔木兹海峡危机及其全球贸易影响", 5, reviewed = false),
        Reference("美国与伊朗战争持续，地区安全格局发生重大变化", 5, reviewed = false),
        Reference("国际危机组织：2026年全球十大冲突", 5, reviewed = false)
    )

    private val referenceFeatureSets: List<Set<String>> by lazy {
        REFERENCES.map { extractFeatures(it.title).keys }
    }
    private val inverseDocumentFrequency: Map<String, Double> by lazy {
        val documentFrequency = mutableMapOf<String, Int>()
        referenceFeatureSets.forEach { features ->
            features.forEach { feature ->
                documentFrequency[feature] = (documentFrequency[feature] ?: 0) + 1
            }
        }
        documentFrequency.mapValues { (_, count) ->
            ln((activeReferences.size + 1.0) / (count + 1.0)) + 1.0
        }
    }
    private val referenceVectors: List<Map<String, Double>> by lazy {
        activeReferences.map { vectorize(it.title, 1.0) }
    }

    fun rate(title: String, summary: String = "", body: String = ""): Int {
        if (activeReferences.isEmpty()) return 4
        val normalizedTitle = normalize(title)
        activeReferences.firstOrNull { normalize(it.title) == normalizedTitle }?.let { return it.level }
        val titleVector = vectorize(title, 1.0)
        val summaryVector = vectorize(summary, 1.0)
        val bodyVector = vectorize(body.take(MAX_BODY_CHARS), 1.0)

        val ranked = activeReferences.indices.map { index ->
            val similarity =
                cosine(titleVector, referenceVectors[index]) * TITLE_WEIGHT +
                cosine(summaryVector, referenceVectors[index]) * SUMMARY_WEIGHT +
                cosine(bodyVector, referenceVectors[index]) * BODY_WEIGHT
            index to similarity
        }.sortedByDescending { it.second }

        val nearest = ranked.take(NEIGHBOR_COUNT)
        val totalWeight = nearest.sumOf { (_, similarity) -> similarity * similarity }
        if (totalWeight <= MIN_SIMILARITY_WEIGHT) return medianReferenceLevel()

        val weightedLevel = nearest.sumOf { (index, similarity) ->
            activeReferences[index].level * similarity * similarity
        } / totalWeight

        return weightedLevel.roundToInt().coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\t\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun vectorize(text: String, fieldWeight: Double): Map<String, Double> {
        val normalized = normalize(text)
        if (normalized.isBlank()) return emptyMap()

        val counts = extractFeatures(normalized)
        if (counts.isEmpty()) return emptyMap()

        // Sublinear term frequency keeps repeated body wording from dominating.
        return counts.mapValues { (feature, count) ->
            (1.0 + ln(count)) * (inverseDocumentFrequency[feature] ?: 1.0) * fieldWeight
        }
    }

    private fun extractFeatures(normalized: String): Map<String, Double> {
        val counts = mutableMapOf<String, Double>()
        val cjkRuns = Regex("[\\u4E00-\\u9FFF]+")
        cjkRuns.findAll(normalized).forEach { match ->
            val chars = match.value
            for (size in 2..3) {
                if (chars.length < size) continue
                for (start in 0..chars.length - size) {
                    val feature = "c$size:" + chars.substring(start, start + size)
                    counts[feature] = (counts[feature] ?: 0.0) + 1.0
                }
            }
        }
        Regex("[a-z0-9]+").findAll(normalized).forEach { match ->
            val feature = "w:" + match.value
            counts[feature] = (counts[feature] ?: 0.0) + 1.0
        }
        return counts
    }

    private fun cosine(left: Map<String, Double>, right: Map<String, Double>): Double {
        if (left.isEmpty() || right.isEmpty()) return 0.0
        var dot = 0.0
        var leftNorm = 0.0
        var rightNorm = 0.0
        left.forEach { (feature, value) ->
            leftNorm += value * value
            val other = right[feature]
            if (other != null) dot += value * other
        }
        right.values.forEach { value -> rightNorm += value * value }
        if (dot <= 0.0 || leftNorm <= 0.0 || rightNorm <= 0.0) return 0.0
        return dot / (sqrt(leftNorm) * sqrt(rightNorm))
    }

    private fun medianReferenceLevel(): Int {
        val sorted = activeReferences.map { it.level }.sorted()
        return sorted[sorted.size / 2]
    }

    private const val TITLE_WEIGHT = 0.65
    private const val SUMMARY_WEIGHT = 0.25
    private const val BODY_WEIGHT = 0.10
    private const val NEIGHBOR_COUNT = 5
    private const val MAX_BODY_CHARS = 8_000
    private const val MIN_SIMILARITY_WEIGHT = 1e-12
    private const val MIN_LEVEL = 1
    private const val MAX_LEVEL = 5
}
