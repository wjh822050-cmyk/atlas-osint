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

    // Sample calibration set cleared at the user's request; rebuild with deduplicated, reviewed examples.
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
