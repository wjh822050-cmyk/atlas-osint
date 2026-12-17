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

    internal data class Candidate(
        val title: String,
        val originalTitle: String,
        val sourceUrl: String,
        val level: Int
    )

    // User-approved level-one sample batch. Kept in the calibration database,
    // but not activated until the other levels are populated to avoid one-class bias.
    internal val LEVEL_ONE_CANDIDATES = listOf(
        Candidate(
            "Orchard Park居民庆祝100岁生日",
            "OP resident celebrates 100th birthday",
            "https://www.beenews.com/orchard_park_bee/news/op-resident-celebrates-100th-birthday/article_3d625656-f2e3-42d9-be3c-745f24f1ffdf.html",
            1
        ),
        Candidate(
            "Nippenose Valley居民庆祝100岁生日",
            "Nippenose Valley Village resident celebrates 100th birthday",
            "https://www.sungazette.com/life/lifestyle-news/2026/08/nippenose-valley-village-resident-celebrates-100th-birthday/",
            1
        ),
        Candidate(
            "Flagler County居民庆祝100岁生日",
            "Flagler County resident celebrates 100th birthday",
            "https://www.observerlocalnews.com/article/flagler-county-resident-celebrates-100th-birthday",
            1
        ),
        Candidate(
            "Charleston居民庆祝100岁生日",
            "Charleston resident celebrates 100th birthday",
            "https://www.wowktv.com/video/charleston-resident-celebrates-100th-birthday/9729992/",
            1
        ),
        Candidate(
            "Lawrenceville长期居民庆祝100岁生日",
            "Lifelong Lawrenceville Resident Celebrates 100th Birthday",
            "https://lvpgh.com/marge-westwood-100/",
            1
        ),
        Candidate(
            "Wysox居民庆祝90岁生日",
            "Wysox resident celebrates 90th birthday",
            "https://www.thedailyreview.com/news/local/wysox-resident-celebrates-90th-birthday/image_48f167d5-2383-50e2-a15c-8baa0344988c.html",
            1
        ),
        Candidate(
            "Nevada City长期居民庆祝90岁生日",
            "Longtime resident celebrates 90th birthday",
            "https://www.theunion.com/news/local-news/longtime-resident-celebrates-90th-birthday/article_aa558961-59a8-552e-b717-55ac16caf765.html",
            1
        ),
        Candidate(
            "San Fernando居民庆祝95岁生日",
            "Local Resident Celebrates 95th Birthday",
            "https://sanfernandosun.com/2024/03/20/local-resident-celebrates-95th-birthday/",
            1
        ),
        Candidate(
            "学生赢得Myrtle Beach高尔夫主题绘画比赛",
            "Keith Barrieault, AAST student, wins golf art contest",
            "https://www.myhorrynews.com/news/local-student-wins-art-contest-celebrating-100-year-celebration-of-golf-in-myrtle-beach/article_9f0a2946-3fd8-468b-b71b-b08649797485.html",
            1
        ),
        Candidate(
            "Schuylerville花园俱乐部公布2026年花展结果",
            "Results From the 2026 Schuylerville Garden Club Flower Show",
            "https://saratogatodaynewspaper.com/results-from-the-2026-schuylerville-garden-club-flower-show/",
            1
        ),
        Candidate(
            "Wilmington花园俱乐部公布花展获奖者",
            "WGC names Flower Show winners",
            "https://www.wnewsj.com/2018/07/09/wgc-names-flower-show-winners/",
            1
        ),
        Candidate(
            "社区拼布展览获得成功",
            "Quilting exhibit huge success",
            "https://www.columbiavalleypioneer.com/quilting-exhibit-huge-success/",
            1
        ),
        Candidate(
            "Mishawaka居民Elsie DeMeulenaere庆祝100岁生日",
            "Local centenarian celebrates 100th birthday",
            "https://www.abc57.com/news/local-centenarian-celebrates-100th-birthday",
            1
        ),
        Candidate(
            "Melksham居民Audrey Barber庆祝100岁生日",
            "Local resident celebrates 100th birthday",
            "https://melkshamnews.com/local-resident-celebrates-100th-birthday/",
            1
        ),
        Candidate(
            "Port Charlotte学生Madison Davis赢得绘画比赛",
            "Madison Davis wins student art contest",
            "https://ufdcimages.uflib.ufl.edu/AA/00/06/85/31/00142/11-07-2019.pdf#page=22",
            1
        ),
        Candidate(
            "La Conner学生Halley Oh获得艺术奖",
            "Oh so good: Student wins art award",
            "https://www.laconnerweeklynews.com/story/2024/03/20/news/oh-so-good-student-wins-art-award/10267.html",
            1
        ),
        Candidate(
            "Southwood学生赢得Earth Day绘画比赛",
            "Southwood Middle School student wins Earth Day art contest",
            "https://communitynewspapers.com/palmetto-bay-news/southwood-middle-school-student-wins-villages-earth-day-art-contest/",
            1
        ),
        Candidate(
            "Bonsack学生赢得州级艺术比赛",
            "Bonsack student wins statewide Water Is Life art contest",
            "https://vintonmessenger.com/bonsack-student-wins-statewide-water-is-life-art-contest/",
            1
        ),
        Candidate(
            "New Haven居民Verna Mayer庆祝100岁生日",
            "New Haven resident celebrates 100th birthday on Christmas",
            "https://www.cbsnews.com/amp/detroit/news/new-haven-resident-celebrates-100th-birthday-on-christmas/",
            1
        ),
        Candidate(
            "Woodbridge花园俱乐部成员获得花展奖项",
            "Garden club members receive awards",
            "https://www.woodbridgetownnews.com/news/garden-club-members-receive-awards",
            1
        )
    )

    // Activate calibration only after reviewed samples from multiple levels are available.
    internal val REFERENCES = emptyList<Reference>()

    private val activeReferences = REFERENCES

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
