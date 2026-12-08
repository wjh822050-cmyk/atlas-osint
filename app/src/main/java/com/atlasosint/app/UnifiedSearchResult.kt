package com.atlasosint.app

/**
 * Common client-side representation for results returned by different public sources.
 *
 * Publication and collection timestamps are kept separate.
 */
enum class UnifiedSearchSourceType {
    NEWS,
    ACADEMIC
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

