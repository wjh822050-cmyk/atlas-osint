package com.atlasosint.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal class ResearchTaskDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_TASKS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_OBJECTIVE TEXT NOT NULL,
                $COLUMN_CREATED_AT INTEGER NOT NULL,
                $COLUMN_STATUS TEXT NOT NULL
            )
            """.trimIndent()
        )
        createQuestionsTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createQuestionsTable(db)
    }

    private fun createQuestionsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_QUESTIONS (
                $QUESTION_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $QUESTION_TASK_ID INTEGER NOT NULL,
                $QUESTION_TEXT TEXT NOT NULL,
                $QUESTION_POSITION INTEGER NOT NULL,
                FOREIGN KEY($QUESTION_TASK_ID) REFERENCES $TABLE_TASKS($COLUMN_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_questions_task ON $TABLE_QUESTIONS($QUESTION_TASK_ID, $QUESTION_POSITION)")
    }

    fun insertTask(objective: String, createdAt: Long): Long {
        val values = ContentValues().apply {
            put(COLUMN_OBJECTIVE, objective)
            put(COLUMN_CREATED_AT, createdAt)
            put(COLUMN_STATUS, STATUS_PENDING)
        }
        return writableDatabase.insertOrThrow(TABLE_TASKS, null, values)
    }

    fun getTasks(): List<ResearchTask> {
        val tasks = mutableListOf<ResearchTask>()
        readableDatabase.query(
            TABLE_TASKS,
            arrayOf(COLUMN_ID, COLUMN_OBJECTIVE, COLUMN_CREATED_AT, COLUMN_STATUS),
            null, null, null, null,
            "$COLUMN_CREATED_AT DESC, $COLUMN_ID DESC"
        ).use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(COLUMN_ID)
            val objectiveIndex = cursor.getColumnIndexOrThrow(COLUMN_OBJECTIVE)
            val createdAtIndex = cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT)
            val statusIndex = cursor.getColumnIndexOrThrow(COLUMN_STATUS)
            while (cursor.moveToNext()) {
                tasks += ResearchTask(
                    id = cursor.getLong(idIndex),
                    objective = cursor.getString(objectiveIndex),
                    createdAt = cursor.getLong(createdAtIndex),
                    status = cursor.getString(statusIndex)
                )
            }
        }
        return tasks
    }

    fun getQuestions(taskId: Long): List<ResearchQuestion> {
        val questions = mutableListOf<ResearchQuestion>()
        readableDatabase.query(
            TABLE_QUESTIONS,
            arrayOf(QUESTION_ID, QUESTION_TASK_ID, QUESTION_TEXT, QUESTION_POSITION),
            "$QUESTION_TASK_ID = ?",
            arrayOf(taskId.toString()),
            null, null,
            "$QUESTION_POSITION ASC, $QUESTION_ID ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                questions += ResearchQuestion(
                    id = cursor.getLong(0),
                    taskId = cursor.getLong(1),
                    text = cursor.getString(2),
                    position = cursor.getInt(3)
                )
            }
        }
        return questions
    }

    fun replaceQuestions(taskId: Long, questions: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_QUESTIONS, "$QUESTION_TASK_ID = ?", arrayOf(taskId.toString()))
            questions.forEachIndexed { index, text ->
                val values = ContentValues().apply {
                    put(QUESTION_TASK_ID, taskId)
                    put(QUESTION_TEXT, text.trim())
                    put(QUESTION_POSITION, index)
                }
                db.insertOrThrow(TABLE_QUESTIONS, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateQuestion(questionId: Long, text: String) {
        val values = ContentValues().apply { put(QUESTION_TEXT, text.trim()) }
        writableDatabase.update(TABLE_QUESTIONS, values, "$QUESTION_ID = ?", arrayOf(questionId.toString()))
    }

    fun addQuestion(taskId: Long, text: String) {
        val position = getQuestions(taskId).size
        val values = ContentValues().apply {
            put(QUESTION_TASK_ID, taskId)
            put(QUESTION_TEXT, text.trim())
            put(QUESTION_POSITION, position)
        }
        writableDatabase.insertOrThrow(TABLE_QUESTIONS, null, values)
    }

    fun deleteQuestion(questionId: Long) {
        writableDatabase.delete(TABLE_QUESTIONS, "$QUESTION_ID = ?", arrayOf(questionId.toString()))
    }

    companion object {
        private const val DATABASE_NAME = "atlas_research.db"
        private const val DATABASE_VERSION = 2
        private const val TABLE_TASKS = "research_tasks"
        private const val TABLE_QUESTIONS = "research_questions"
        private const val COLUMN_ID = "id"
        private const val COLUMN_OBJECTIVE = "objective"
        private const val COLUMN_CREATED_AT = "created_at"
        private const val COLUMN_STATUS = "status"
        private const val STATUS_PENDING = "待调查"
        private const val QUESTION_ID = "id"
        private const val QUESTION_TASK_ID = "task_id"
        private const val QUESTION_TEXT = "question_text"
        private const val QUESTION_POSITION = "position"
    }
}
