package com.atlasosint.app.core.model

import java.time.Instant

/** Normalized record. Preserve original payloads separately with this provenance. */
data class PublicRecord(
    val id: String,
    val sourceId: String,
    val canonicalUrl: String,
    val title: String?,
    val text: String?,
    val mediaUrls: List<String> = emptyList(),
    val languageTag: String? = null,
    val contentType: ContentType,
    val publishedAt: Instant? = null,
    val collectedAt: Instant,
    val contentHash: String? = null,
    val metadata: Map<String, String> = emptyMap()
) {
    init {
        require(id.isNotBlank()) { "Record id must not be blank" }
        require(sourceId.isNotBlank()) { "Source id must not be blank" }
        require(canonicalUrl.isHttpUrl()) { "Record URL must use HTTP or HTTPS" }
        require(!title.isNullOrBlank() || !text.isNullOrBlank() || mediaUrls.isNotEmpty()) {
            "A record must contain a title, text, or media reference"
        }
        require(mediaUrls.all { it.isHttpUrl() }) { "Media references must use HTTP or HTTPS" }
    }
}

enum class ContentType {
    ARTICLE, SOCIAL_POST, DOCUMENT, DATASET, IMAGE, VIDEO, AUDIO, MAP_DATA, OTHER
}
