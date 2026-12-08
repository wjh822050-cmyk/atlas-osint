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
    val normalizedTitle = result.title.trim().lowercase(Locale.ROOT)
    val placeholderTitles = setOf(
        "no result", "no results", "no results found", "empty result", "n/a", "null",
        "暂无结果", "暂无匹配结果", "没有结果", "未找到结果"
    )
    if (result.id.isBlank() || result.title.isBlank() || normalizedTitle in placeholderTitles ||
        result.sourceName.isBlank() || result.contentHash.isBlank() || result.collectedAt.isBlank() ||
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
