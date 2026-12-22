package com.atlasosint.app.data

data class ResearchSourcePlanItem(
    val id: Long,
    val taskId: Long,
    val category: String,
    val purpose: String,
    val collectionHints: String,
    val relatedQuestions: List<String>,
    val priority: Int
)
