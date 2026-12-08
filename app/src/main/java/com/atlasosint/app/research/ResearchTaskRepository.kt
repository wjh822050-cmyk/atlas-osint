package com.atlasosint.app.research

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray

class ResearchTaskRepository(context: Context) {
    private val helper = ResearchTaskDbHelper(context.applicationContext)

    fun getAll(): List<ResearchTask> =
        helper.readableDatabase.query(
            "research_tasks", null, null, null, null, null, "updated_at DESC"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toResearchTask())
            }
        }

    fun getById(id: String): ResearchTask? =
        helper.readableDatabase.query(
            "research_tasks", null, "id = ?", arrayOf(id), null, null, null, "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.toResearchTask() else null
        }

    fun insert(task: ResearchTask) {
        helper.writableDatabase.insertOrThrow("research_tasks", null, task.toContentValues())
    }

    fun update(task: ResearchTask) {
        val changed = helper.writableDatabase.update(
            "research_tasks", task.toContentValues(), "id = ?", arrayOf(task.id)
        )
        check(changed == 1) { "研究任务不存在或已被删除" }
    }

    fun delete(id: String) {
        helper.writableDatabase.delete("research_tasks", "id = ?", arrayOf(id))
    }

    fun close() = helper.close()

    private fun ResearchTask.toContentValues() = ContentValues().apply {
        put("id", id)
        put("task_number", taskNumber)
        put("title", title)
        put("original_question", originalQuestion)
        put("research_object", researchObject)
        put("topics", topics)
        put("time_range", timeRange)
        put("geographic_scope", geographicScope)
        put("core_questions", JSONArray(coreQuestions).toString())
        put("research_focus", researchFocus)
        put("status", status)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
    }

    private fun Cursor.toResearchTask(): ResearchTask {
        val questions = runCatching {
            val json = JSONArray(getString(getColumnIndexOrThrow("core_questions")))
            (0 until json.length()).map { json.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        return ResearchTask(
            id = getString(getColumnIndexOrThrow("id")),
            taskNumber = getString(getColumnIndexOrThrow("task_number")),
            title = getString(getColumnIndexOrThrow("title")),
            originalQuestion = getString(getColumnIndexOrThrow("original_question")),
            researchObject = getString(getColumnIndexOrThrow("research_object")),
            topics = getString(getColumnIndexOrThrow("topics")),
            timeRange = getString(getColumnIndexOrThrow("time_range")),
            geographicScope = getString(getColumnIndexOrThrow("geographic_scope")),
            coreQuestions = questions,
            researchFocus = getString(getColumnIndexOrThrow("research_focus")),
            status = getString(getColumnIndexOrThrow("status")),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            updatedAt = getLong(getColumnIndexOrThrow("updated_at"))
        )
    }
}

private class ResearchTaskDbHelper(context: Context) :
    SQLiteOpenHelper(context, "atlas_osint_research.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE research_tasks (
                id TEXT NOT NULL PRIMARY KEY,
                task_number TEXT NOT NULL UNIQUE,
                title TEXT NOT NULL,
                original_question TEXT NOT NULL,
                research_object TEXT NOT NULL,
                topics TEXT NOT NULL,
                time_range TEXT NOT NULL,
                geographic_scope TEXT NOT NULL,
                core_questions TEXT NOT NULL,
                research_focus TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_research_tasks_updated_at ON research_tasks(updated_at)")
        db.execSQL("CREATE INDEX index_research_tasks_status ON research_tasks(status)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Initial schema is version 1. Future changes must use explicit migrations.
    }
}
