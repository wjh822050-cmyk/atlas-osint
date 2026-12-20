package com.atlasosint.app

import com.google.gson.Gson
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Local deterministic impact rating calibrated by the user-approved reference dataset.
 * This is lexical similarity, not semantic inference or model training.
 */
internal object ImpactRatingEngine {
    internal data class Reference(
        val id: Int,
        val title: String,
        val sourceTitle: String,
        val sourceUrl: String,
        val level: Int,
        val reason: String
    )

    internal data class RatingResult(
        val level: Int,
        val confidence: Double,
        val reference: Reference?,
        val isExactMatch: Boolean
    )

    private data class Dataset(val records: List<Record> = emptyList())
    private data class Record(
        val id: Int = 0,
        val title: String = "",
        val source_title: String = "",
        val source_url: String = "",
        val human_grade: Int = 0,
        val status: String = "",
        val reason: String = ""
    )

    fun loadReferences(json: String): List<Reference> {
        val dataset = Gson().fromJson(json, Dataset::class.java) ?: Dataset()
        return dataset.records
            .asSequence()
            .filter { it.status == "user_approved" && it.human_grade in MIN_LEVEL..MAX_LEVEL && it.title.isNotBlank() }
            .distinctBy { normalize(it.title) }
            .map {
                Reference(
                    id = it.id,
                    title = it.title,
                    sourceTitle = it.source_title,
                    sourceUrl = it.source_url,
                    level = it.human_grade,
                    reason = it.reason
                )
            }
            .toList()
    }

    fun rate(
        title: String,
        summary: String = "",
        body: String = "",
        references: List<Reference>
    ): RatingResult {
        if (references.isEmpty()) return RatingResult(DEFAULT_LEVEL, 0.0, null, false)
        val normalizedTitle = normalize(title)
        references.firstOrNull { normalize(it.title) == normalizedTitle }?.let {
            return RatingResult(it.level, 1.0, it, true)
        }

        val idf = inverseDocumentFrequency(references)
        val titleVector = vectorize(title, idf)
        val summaryVector = vectorize(summary, idf)
        val bodyVector = vectorize(body.take(MAX_BODY_CHARS), idf)
        if (titleVector.isEmpty()) return RatingResult(DEFAULT_LEVEL, 0.0, null, false)

        val ranked = references.map { reference ->
            val referenceVector = vectorize(reference.title, idf)
            val similarity =
                cosine(titleVector, referenceVector) * TITLE_WEIGHT +
                cosine(summaryVector, referenceVector) * SUMMARY_WEIGHT +
                cosine(bodyVector, referenceVector) * BODY_WEIGHT
            reference to similarity
        }.sortedByDescending { it.second }

        val best = ranked.firstOrNull() ?: return RatingResult(DEFAULT_LEVEL, 0.0, null, false)
        if (best.second < MIN_CONFIDENCE) {
            return RatingResult(DEFAULT_LEVEL, best.second, null, false)
        }

        val nearest = ranked.take(NEIGHBOR_COUNT).filter { it.second >= MIN_CONFIDENCE }
        val totalWeight = nearest.sumOf { (_, similarity) -> similarity * similarity }
        if (totalWeight <= 0.0) return RatingResult(DEFAULT_LEVEL, best.second, null, false)

        val weightedLevel = nearest.sumOf { (reference, similarity) ->
            reference.level * similarity * similarity
        } / totalWeight
        return RatingResult(
            level = weightedLevel.roundToInt().coerceIn(MIN_LEVEL, MAX_LEVEL),
            confidence = best.second.coerceIn(0.0, 1.0),
            reference = best.first,
            isExactMatch = false
        )
    }

    private fun inverseDocumentFrequency(references: List<Reference>): Map<String, Double> {
        val documentFrequency = mutableMapOf<String, Int>()
        references.forEach { reference ->
            extractFeatures(normalize(reference.title)).keys.forEach { feature ->
                documentFrequency[feature] = (documentFrequency[feature] ?: 0) + 1
            }
        }
        return documentFrequency.mapValues { (_, count) ->
            ln((references.size + 1.0) / (count + 1.0)) + 1.0
        }
    }

    private fun vectorize(text: String, idf: Map<String, Double>): Map<String, Double> {
        val normalized = normalize(text)
        if (normalized.isBlank()) return emptyMap()
        return extractFeatures(normalized).mapValues { (feature, count) ->
            (1.0 + ln(count)) * (idf[feature] ?: 1.0)
        }
    }

    private fun extractFeatures(text: String): Map<String, Double> {
        val counts = mutableMapOf<String, Double>()
        Regex("[\\u4E00-\\u9FFF]+").findAll(text).forEach { match ->
            val chars = match.value
            for (size in 2..3) {
                if (chars.length < size) continue
                for (start in 0..chars.length - size) {
                    val feature = "c$size:" + chars.substring(start, start + size)
                    counts[feature] = (counts[feature] ?: 0.0) + 1.0
                }
            }
        }
        Regex("[a-z0-9]+").findAll(text).forEach { match ->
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
            dot += value * (right[feature] ?: 0.0)
        }
        right.values.forEach { value -> rightNorm += value * value }
        if (dot <= 0.0 || leftNorm <= 0.0 || rightNorm <= 0.0) return 0.0
        return dot / (sqrt(leftNorm) * sqrt(rightNorm))
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\\t\\r\\n]+"""), " ")
            .replace(Regex("""\\s+"""), " ")
            .trim()

    private const val TITLE_WEIGHT = 0.70
    private const val SUMMARY_WEIGHT = 0.20
    private const val BODY_WEIGHT = 0.10
    private const val NEIGHBOR_COUNT = 5
    private const val MAX_BODY_CHARS = 8_000
    private const val MIN_CONFIDENCE = 0.035
    private const val DEFAULT_LEVEL = 3
    private const val MIN_LEVEL = 1
    private const val MAX_LEVEL = 5
}
