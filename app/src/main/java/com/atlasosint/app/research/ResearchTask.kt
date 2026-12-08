package com.atlasosint.app.research

data class ResearchTask(
    val id: String,
    val taskNumber: String,
    val title: String,
    val originalQuestion: String,
    val researchObject: String,
    val topics: String,
    val timeRange: String,
    val geographicScope: String,
    val coreQuestions: List<String>,
    val researchFocus: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val researchOverview: String = "",
    val potentialActors: String = "",
    val sources: List<ResearchSource> = emptyList(),
    val citations: List<ResearchCitation> = emptyList(),
    val investigationQuestions: List<String> = emptyList(),
    val informationNeeds: List<String> = emptyList(),
    val unresolvedQuestions: List<String> = emptyList(),
    val informationCollectionPlan: InformationCollectionPlan? = null
)

data class ResearchTaskDraft(
    val title: String,
    val originalQuestion: String,
    val researchObject: String,
    val topics: String,
    val timeRange: String,
    val geographicScope: String,
    val coreQuestions: List<String>,
    val researchFocus: String = "",
    val researchOverview: String = "",
    val potentialActors: String = "",
    val sources: List<ResearchSource> = emptyList(),
    val citations: List<ResearchCitation> = emptyList()
)

data class ResearchSource(
    val title: String,
    val uri: String
)

data class ResearchCitation(
    val excerpt: String,
    val sources: List<ResearchSource>
)

object ResearchTaskStatus {
    const val NOT_STARTED = "待开始"
    const val IN_PROGRESS = "进行中"
    const val COMPLETED = "已完成"
    const val PAUSED = "已暂停"
}
