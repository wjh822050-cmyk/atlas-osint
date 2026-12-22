package com.atlasosint.app.data

data class CollectedResearchItem(
    val id: Long,
    val taskId: Long,
    val researchQuestion: String,
    val title: String,
    val url: String,
    val source: String,
    val publishedAt: String,
    val summary: String,
    val collectedAt: Long
)
