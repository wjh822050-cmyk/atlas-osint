package com.atlasosint.app.core.connector

import com.atlasosint.app.core.model.SourceDescriptor
import com.atlasosint.app.core.storage.AtlasRepository
import com.atlasosint.app.core.storage.CollectionRunStatus
import java.time.Instant

data class CollectionExecutionResult(
    val runId: String, val status: CollectionRunStatus, val itemsSeen: Int, val itemsSaved: Int,
    val nextCursor: String?, val warnings: List<String> = emptyList(), val errorMessage: String? = null
)

/** Runs a connector and persists its batch before closing the durable run ledger. */
class CollectionPipeline(private val repository: AtlasRepository) {
    fun execute(connector: PublicSourceConnector, source: SourceDescriptor, request: CollectionRequest): CollectionExecutionResult {
        val run = repository.startCollectionRun(source.id, connector.id)
        return try {
            val batch = connector.collect(source, request)
            val saved = repository.saveRecords(batch.records)
            val status = if (batch.warnings.isEmpty()) CollectionRunStatus.SUCCEEDED else CollectionRunStatus.PARTIAL
            repository.finishCollectionRun(run.id, status, batch.records.size, saved, batch.nextCursor,
                batch.warnings.takeIf { it.isNotEmpty() }?.joinToString("\n"), batch.completedAt)
            CollectionExecutionResult(run.id, status, batch.records.size, saved, batch.nextCursor, batch.warnings)
        } catch (error: Exception) {
            val message = error.message ?: error.javaClass.simpleName
            repository.finishCollectionRun(run.id, CollectionRunStatus.FAILED, 0, 0, errorMessage = message, finishedAt = Instant.now())
            CollectionExecutionResult(run.id, CollectionRunStatus.FAILED, 0, 0, null, errorMessage = message)
        }
    }
}
