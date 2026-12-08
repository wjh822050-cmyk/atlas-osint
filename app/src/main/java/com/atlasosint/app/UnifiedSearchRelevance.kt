package com.atlasosint.app

import java.text.Normalizer
import java.util.Locale

/**
 * Returns null when not every query term is present. Exact phrase matches in
 * titles rank highest, followed by phrase matches in excerpts and term coverage.
 */
internal fun searchRelevanceScore(query: String, title: String, excerpt: String?): Int? {
    val normalizedQuery = normalizeSearchText(query)
    val terms = normalizedQuery.split(Regex("\\s+")).filter(String::isNotBlank).distinct()
    if (terms.isEmpty()) return null

    val normalizedTitle = normalizeSearchText(title)
    val normalizedExcerpt = normalizeSearchText(excerpt.orEmpty())
    val allTermsMatch = terms.all { term ->
        containsSearchTerm(normalizedTitle, term) || containsSearchTerm(normalizedExcerpt, term)
    }
    if (!allTermsMatch) return null

    val phraseBonus = when {
        containsSearchPhrase(normalizedTitle, normalizedQuery) -> 1_000
        containsSearchPhrase(normalizedExcerpt, normalizedQuery) -> 500
        else -> 0
    }
    val titleCoverage = terms.count { containsSearchTerm(normalizedTitle, it) }
    val excerptCoverage = terms.count { containsSearchTerm(normalizedExcerpt, it) }
    return phraseBonus + titleCoverage * 100 + excerptCoverage * 20
}

internal fun rankUnifiedSearchResults(
    results: List<UnifiedSearchResult>,
    query: String
): List<UnifiedSearchResult> = results.mapNotNull { result ->
    searchRelevanceScore(query, result.title, result.excerpt)?.let { score -> result to score }
}.sortedWith(
    compareByDescending<Pair<UnifiedSearchResult, Int>> { it.second }
        .thenByDescending { it.first.publishedAt ?: it.first.sourceUpdatedAt ?: "" }
        .thenBy { it.first.title.lowercase(Locale.ROOT) }
).map { it.first }

private fun normalizeSearchText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

private fun containsSearchTerm(text: String, term: String): Boolean {
    if (text.isBlank()) return false
    if (containsCjkCharacters(term)) return text.contains(term)
    return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(term)}(?![\\p{L}\\p{N}])")
        .containsMatchIn(text)
}

private fun containsSearchPhrase(text: String, phrase: String): Boolean {
    if (text.isBlank() || phrase.isBlank()) return false
    if (containsCjkCharacters(phrase)) return text.contains(phrase)
    return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])")
        .containsMatchIn(text)
}

private fun containsCjkCharacters(value: String): Boolean = value.any { character ->
    val codePoint = character.code
    codePoint in 0x4E00..0x9FFF ||
        codePoint in 0x3040..0x30FF ||
        codePoint in 0xAC00..0xD7AF
}
