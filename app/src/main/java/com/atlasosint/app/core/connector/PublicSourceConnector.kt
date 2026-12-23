package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.PublicRecord
import com.atlasosint.app.core.model.SourceCandidate
import com.atlasosint.app.core.model.SourceDescriptor
import java.time.Instant

/** Adapts a public source type to ATLAS's shared collection contract. */
interface PublicSourceConnector {
    val id: String

    fun discover(seed: DiscoverySeed): List<SourceCandidate>

    fun collect(source: SourceDescriptor, request: CollectionRequest): CollectionBatch
}

data class DiscoverySeed(
    val query: String? = null,
    val startingUrls: List<String> = emptyList(),
    val languageHints: Set<String> = emptySet()
)

data class CollectionRequest(
    val since: Instant? = null,
    val cursor: String? = null,
    val itemLimit: Int = 100
) {
    init {
        require(itemLimit in 1..10_000) { "Item limit must be between 1 and 10000" }
    }
}

data class CollectionBatch(
    val records: List<PublicRecord>,
    val nextCursor: String? = null,
    val completedAt: Instant,
    val warnings: List<String> = emptyList()
)
