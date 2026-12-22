package com.atlasosint.app.data

import android.content.Context

internal class ResearchTaskRepository(context: Context) {
    private val database = ResearchTaskDatabase(context.applicationContext)

    fun create(objective: String): Long {
        require(ResearchTaskValidator.isValid(objective)) { "调查目标不能为空" }
        return database.insertTask(objective.trim(), System.currentTimeMillis())
    }

    fun getAll(): List<ResearchTask> = database.getTasks()

    fun close() = database.close()
}
