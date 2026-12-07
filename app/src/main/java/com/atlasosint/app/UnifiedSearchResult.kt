package com.atlasosint.app

/**
 * Common client-side representation for results returned by different public sources.
 *
 * Source-specific timestamps stay separate: RSS publication time is not interchangeable
 * with a government catalogue's metadata-modified time.
 */
enum class UnifiedSearchSourceType {
    NEWS,
    GOVERNMENT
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

/** Converts an RSS article while retaining the selected feed's publisher identity. */
fun RssNewsArticle.toUnifiedSearchResult(provider: RssNewsProvider): UnifiedSearchResult =
    UnifiedSearchResult(
        id = "${UnifiedSearchSourceType.NEWS.name.lowercase()}:$contentHash",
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

/**
 * Converts catalogue metadata without misrepresenting its modified timestamp as
 * a publication date. Region is populated only for the three explicitly integrated
 * government catalogues; unknown sources remain unclassified.
 */
fun GovernmentDataset.toUnifiedSearchResult(): UnifiedSearchResult {
    val normalizedSource = sourceName.trim().lowercase()
    val region = when (normalizedSource) {
        "data.gov" -> "US"
        "data.europa.eu" -> "EU"
        "data.gov.uk" -> "UK"
        else -> null
    }
    return UnifiedSearchResult(
        id = "${UnifiedSearchSourceType.GOVERNMENT.name.lowercase()}:$contentHash",
        title = title,
        url = url,
        sourceName = sourceName,
        sourceType = UnifiedSearchSourceType.GOVERNMENT,
        region = region,
        publishedAt = null,
        sourceUpdatedAt = modifiedAt,
        collectedAt = collectedAt,
        excerpt = excerpt,
        contentHash = contentHash,
        publisher = publisher
    )
}
