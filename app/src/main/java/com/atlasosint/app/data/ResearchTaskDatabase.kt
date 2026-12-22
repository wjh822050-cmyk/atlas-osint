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
        createSourcePlanTable(db)
        createCollectedItemsTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createQuestionsTable(db)
        if (oldVersion < 3) createSourcePlanTable(db)
        if (oldVersion < 4) createCollectedItemsTable(db)
    }

    private fun createSourcePlanTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SOURCE_PLAN (
                $PLAN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $PLAN_TASK_ID INTEGER NOT NULL,
                $PLAN_CATEGORY TEXT NOT NULL,
                $PLAN_PURPOSE TEXT NOT NULL,
                $PLAN_HINTS TEXT NOT NULL,
                $PLAN_RELATED_QUESTIONS TEXT NOT NULL,
                $PLAN_PRIORITY INTEGER NOT NULL,
                FOREIGN KEY($PLAN_TASK_ID) REFERENCES $TABLE_TASKS($COLUMN_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_source_plan_task ON $TABLE_SOURCE_PLAN($PLAN_TASK_ID, $PLAN_PRIORITY)")
    }

    private fun createCollectedItemsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_COLLECTED_ITEMS (
                $ITEM_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $ITEM_TASK_ID INTEGER NOT NULL,
                $ITEM_QUESTION TEXT NOT NULL,
                $ITEM_TITLE TEXT NOT NULL,
                $ITEM_URL TEXT NOT NULL,
                $ITEM_SOURCE TEXT NOT NULL,
                $ITEM_PUBLISHED TEXT NOT NULL,
                $ITEM_SUMMARY TEXT NOT NULL,
                $ITEM_COLLECTED_AT INTEGER NOT NULL,
                UNIQUE($ITEM_TASK_ID, $ITEM_URL),
                FOREIGN KEY($ITEM_TASK_ID) REFERENCES $TABLE_TASKS($COLUMN_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_collected_task ON $TABLE_COLLECTED_ITEMS($ITEM_TASK_ID, $ITEM_COLLECTED_AT DESC)")
    }

    fun saveCollectedItems(taskId: Long, items: List<CollectedResearchItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEach { item ->
                val values = ContentValues().apply {
                    put(ITEM_TASK_ID, taskId)
                    put(ITEM_QUESTION, item.researchQuestion)
                    put(ITEM_TITLE, item.title)
                    put(ITEM_URL, item.url)
                    put(ITEM_SOURCE, item.source)
                    put(ITEM_PUBLISHED, item.publishedAt)
                    put(ITEM_SUMMARY, item.summary)
                    put(ITEM_COLLECTED_AT, item.collectedAt)
                }
                db.insertWithOnConflict(TABLE_COLLECTED_ITEMS, null, values, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getCollectedItems(taskId: Long): List<CollectedResearchItem> {
        val items = mutableListOf<CollectedResearchItem>()
        readableDatabase.query(
            TABLE_COLLECTED_ITEMS,
            arrayOf(ITEM_ID, ITEM_TASK_ID, ITEM_QUESTION, ITEM_TITLE, ITEM_URL, ITEM_SOURCE, ITEM_PUBLISHED, ITEM_SUMMARY, ITEM_COLLECTED_AT),
            "$ITEM_TASK_ID = ?", arrayOf(taskId.toString()), null, null,
            "$ITEM_COLLECTED_AT DESC, $ITEM_ID DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                items += CollectedResearchItem(
                    id = cursor.getLong(0), taskId = cursor.getLong(1),
                    researchQuestion = cursor.getString(2), title = cursor.getString(3),
                    url = cursor.getString(4), source = cursor.getString(5),
                    publishedAt = cursor.getString(6), summary = cursor.getString(7),
                    collectedAt = cursor.getLong(8)
                )
            }
        }
        return items
    }

    fun getSourcePlan(taskId: Long): List<ResearchSourcePlanItem> {
        val items = mutableListOf<ResearchSourcePlanItem>()
        readableDatabase.query(
            TABLE_SOURCE_PLAN,
            arrayOf(PLAN_ID, PLAN_TASK_ID, PLAN_CATEGORY, PLAN_PURPOSE, PLAN_HINTS, PLAN_RELATED_QUESTIONS, PLAN_PRIORITY),
            "$PLAN_TASK_ID = ?", arrayOf(taskId.toString()), null, null,
            "$PLAN_PRIORITY ASC, $PLAN_ID ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                items += ResearchSourcePlanItem(
                    id = cursor.getLong(0),
                    taskId = cursor.getLong(1),
                    category = cursor.getString(2),
                    purpose = cursor.getString(3),
                    collectionHints = cursor.getString(4),
                    relatedQuestions = cursor.getString(5).split(QUESTION_SEPARATOR).filter { it.isNotBlank() },
                    priority = cursor.getInt(6)
                )
            }
        }
        return items
    }

    fun replaceSourcePlan(taskId: Long, items: List<ResearchSourcePlanItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_SOURCE_PLAN, "$PLAN_TASK_ID = ?", arrayOf(taskId.toString()))
            items.forEach { item ->
                val values = ContentValues().apply {
                    put(PLAN_TASK_ID, taskId)
                    put(PLAN_CATEGORY, item.category)
                    put(PLAN_PURPOSE, item.purpose)
                    put(PLAN_HINTS, item.collectionHints)
                    put(PLAN_RELATED_QUESTIONS, item.relatedQuestions.joinToString(QUESTION_SEPARATOR))
                    put(PLAN_PRIORITY, item.priority)
                }
                db.insertOrThrow(TABLE_SOURCE_PLAN, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        private const val DATABASE_VERSION = 4
        private const val TABLE_TASKS = "research_tasks"
        private const val TABLE_QUESTIONS = "research_questions"
        private const val TABLE_SOURCE_PLAN = "research_source_plan"
        private const val TABLE_COLLECTED_ITEMS = "collected_research_items"
        private const val COLUMN_ID = "id"
        private const val COLUMN_OBJECTIVE = "objective"
        private const val COLUMN_CREATED_AT = "created_at"
        private const val COLUMN_STATUS = "status"
        private const val STATUS_PENDING = "待调查"
        private const val QUESTION_ID = "id"
        private const val QUESTION_TASK_ID = "task_id"
        private const val QUESTION_TEXT = "question_text"
        private const val QUESTION_POSITION = "position"
        private const val PLAN_ID = "id"
        private const val PLAN_TASK_ID = "task_id"
        private const val PLAN_CATEGORY = "category"
        private const val PLAN_PURPOSE = "purpose"
        private const val PLAN_HINTS = "collection_hints"
        private const val PLAN_RELATED_QUESTIONS = "related_questions"
        private const val PLAN_PRIORITY = "priority"
        private const val ITEM_ID = "id"
        private const val ITEM_TASK_ID = "task_id"
        private const val ITEM_QUESTION = "research_question"
        private const val ITEM_TITLE = "title"
        private const val ITEM_URL = "url"
        private const val ITEM_SOURCE = "source"
        private const val ITEM_PUBLISHED = "published_at"
        private const val ITEM_SUMMARY = "summary"
        private const val ITEM_COLLECTED_AT = "collected_at"
        private const val QUESTION_SEPARATOR = "\u001F"
    }
}
