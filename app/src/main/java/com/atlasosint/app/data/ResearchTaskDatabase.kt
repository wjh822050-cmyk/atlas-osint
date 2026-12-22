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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future schema changes must use explicit migrations to preserve user tasks.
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
            null,
            null,
            null,
            null,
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

    companion object {
        private const val DATABASE_NAME = "atlas_research.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_TASKS = "research_tasks"
        private const val COLUMN_ID = "id"
        private const val COLUMN_OBJECTIVE = "objective"
        private const val COLUMN_CREATED_AT = "created_at"
        private const val COLUMN_STATUS = "status"
        private const val STATUS_PENDING = "待调查"
    }
}
