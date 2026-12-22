package com.atlasosint.app.data

data class ResearchTask(
    val id: Long,
    val objective: String,
    val createdAt: Long,
    val status: String
)

internal object ResearchTaskValidator {
    fun isValid(objective: String): Boolean = objective.isNotBlank()
}
