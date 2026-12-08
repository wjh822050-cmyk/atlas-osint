package com.atlasosint.app.research

data class CollectedMaterial(
    val id: String,
    val taskId: String,
    val relatedWorkstreams: List<String>,
    val relatedQuestions: List<String>,
    val queryUsed: String,
    val sourceId: String,
    val sourceName: String,
    val channel: String,
    val sourceEndpoint: String,
    val originalUrl: String,
    val title: String,
    val publisher: String,
    val publishedAt: String?,
    val eventTime: String?,
    val author: String?,
    val rawContent: String,
    val rawPayload: String,
    val collectedAt: Long,
    val contentHash: String
)

data class CollectionSourceOutcome(
    val sourceId: String,
    val sourceName: String,
    val channel: String,
    val endpoint: String,
    val relatedWorkstreams: List<String>,
    val itemCount: Int,
    val message: String
)

data class CollectionBatchResult(
    val materials: List<CollectedMaterial>,
    val outcomes: List<CollectionSourceOutcome>
)
