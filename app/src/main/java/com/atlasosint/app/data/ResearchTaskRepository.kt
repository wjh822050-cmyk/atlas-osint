package com.atlasosint.app.data

import android.content.Context

internal class ResearchTaskRepository(context: Context) {
    private val database = ResearchTaskDatabase(context.applicationContext)

    fun create(objective: String): Long {
        require(ResearchTaskValidator.isValid(objective)) { "调查目标不能为空" }
        return database.insertTask(objective.trim(), System.currentTimeMillis())
    }

    fun getAll(): List<ResearchTask> = database.getTasks()

    fun getQuestions(taskId: Long): List<ResearchQuestion> = database.getQuestions(taskId)

    fun saveGeneratedQuestions(taskId: Long, questions: List<String>) =
        database.replaceQuestions(taskId, questions.filter { it.isNotBlank() }.distinct())

    fun getSourcePlan(taskId: Long): List<ResearchSourcePlanItem> = database.getSourcePlan(taskId)

    fun saveSourcePlan(taskId: Long, items: List<ResearchSourcePlanItem>) =
        database.replaceSourcePlan(taskId, items)

    fun saveCollectedItems(taskId: Long, items: List<CollectedResearchItem>) = database.saveCollectedItems(taskId, items)

    fun getCollectedItems(taskId: Long): List<CollectedResearchItem> = database.getCollectedItems(taskId)

    fun updateQuestion(questionId: Long, text: String) {
        require(text.isNotBlank()) { "问题不能为空" }
        database.updateQuestion(questionId, text)
    }

    fun addQuestion(taskId: Long, text: String) {
        require(text.isNotBlank()) { "问题不能为空" }
        database.addQuestion(taskId, text)
    }

    fun deleteQuestion(questionId: Long) = database.deleteQuestion(questionId)

    fun close() = database.close()
}
