package com.atlasosint.app.core.storage

import java.time.Instant

enum class CollectionRunStatus {
    RUNNING, SUCCEEDED, PARTIAL, FAILED
}

data class CollectionRun(
    val id: String,
    val sourceId: String,
    val connectorId: String,
    val status: CollectionRunStatus,
    val startedAt: Instant,
    val finishedAt: Instant? = null,
    val itemsSeen: Int = 0,
    val itemsSaved: Int = 0,
    val nextCursor: String? = null,
    val errorMessage: String? = null
) {
    init {
        require(id.isNotBlank())
        require(sourceId.isNotBlank())
        require(connectorId.isNotBlank())
        require(itemsSeen >= 0 && itemsSaved >= 0)
        require(itemsSaved <= itemsSeen)
        require((status == CollectionRunStatus.RUNNING) == (finishedAt == null))
        require(status == CollectionRunStatus.RUNNING || finishedAt != null)
    }
}
