package com.atlasosint.app

import java.net.URI
import java.util.Locale

enum class UnifiedSearchSourceType {
    NEWS,
    ACADEMIC,
    GOVERNMENT_DATA
}

data class UnifiedSearchResult(
    val id: String,
    val title: String,
    val url: String,
    val sourceName: String,
    val sourceType: UnifiedSearchSourceType,
    val region: String?,
    val publishedAt: String?,
    val sourceUpdatedAt: String?,
    val collectedAt: String,
    val excerpt: String?,
    val contentHash: String,
    val publisher: String?
)

/** Rejects empty, malformed, placeholder, and unsafe records from every source uniformly. */
internal fun isValidUnifiedSearchResult(result: UnifiedSearchResult): Boolean {
    if (result.id.isBlank() || result.title.isBlank() || result.sourceName.isBlank() ||
        result.contentHash.isBlank() || result.collectedAt.isBlank() ||
        result.url.isBlank() || result.url.length > 2048 || result.url.any(Char::isWhitespace)
    ) return false
    return runCatching {
        val uri = URI(result.url.trim())
        uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") &&
            !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null
    }.getOrDefault(false)
}

fun RssNewsArticle.toUnifiedSearchResult(provider: RssNewsProvider): UnifiedSearchResult =
    UnifiedSearchResult(
        id = UnifiedSearchSourceType.NEWS.name.lowercase() + ":" + contentHash,
        title = title,
        url = url,
        sourceName = provider.displayName,
        sourceType = UnifiedSearchSourceType.NEWS,
        region = null,
        publishedAt = publishedAt,
        sourceUpdatedAt = null,
        collectedAt = collectedAt,
        excerpt = excerpt,
        contentHash = contentHash,
        publisher = provider.displayName
    )
