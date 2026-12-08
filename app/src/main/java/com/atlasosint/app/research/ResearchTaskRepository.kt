package com.atlasosint.app.research

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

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
        put("research_overview", researchOverview)
        put("potential_actors", potentialActors)
        val sourceArray = JSONArray()
        sources.forEach { source ->
            sourceArray.put(JSONObject().put("title", source.title).put("uri", source.uri))
        }
        put("sources", sourceArray.toString())
        val citationArray = JSONArray()
        citations.forEach { citation ->
            val citationSources = JSONArray()
            citation.sources.forEach { source ->
                citationSources.put(JSONObject().put("title", source.title).put("uri", source.uri))
            }
            citationArray.put(
                JSONObject()
                    .put("excerpt", citation.excerpt)
                    .put("sources", citationSources)
            )
        }
        put("citations", citationArray.toString())
        put("investigation_questions", JSONArray(investigationQuestions).toString())
        put("information_needs", JSONArray(informationNeeds).toString())
        put("unresolved_questions", JSONArray(unresolvedQuestions).toString())
        put("information_collection_plan", informationCollectionPlan?.let { CollectionPlanJson.encode(it) } ?: "")
        put("status", status)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
    }

    private fun Cursor.toResearchTask(): ResearchTask {
        val questions = runCatching {
            val json = JSONArray(getString(getColumnIndexOrThrow("core_questions")))
            (0 until json.length()).map { json.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        val sources = runCatching {
            val sourceArray = JSONArray(getString(getColumnIndexOrThrow("sources")))
            (0 until sourceArray.length()).mapNotNull { index ->
                sourceArray.optJSONObject(index)?.let { source ->
                    val title = source.optString("title").trim()
                    val uri = source.optString("uri").trim()
                    if (title.isNotBlank() && uri.isNotBlank()) ResearchSource(title, uri) else null
                }
            }
        }.getOrDefault(emptyList())

        val citations = runCatching {
            val citationArray = JSONArray(getString(getColumnIndexOrThrow("citations")))
            (0 until citationArray.length()).mapNotNull { index ->
                citationArray.optJSONObject(index)?.let { citation ->
                    val excerpt = citation.optString("excerpt").trim()
                    val sourceArray = citation.optJSONArray("sources") ?: JSONArray()
                    val citationSources = (0 until sourceArray.length()).mapNotNull { sourceIndex ->
                        sourceArray.optJSONObject(sourceIndex)?.let { source ->
                            val title = source.optString("title").trim()
                            val uri = source.optString("uri").trim()
                            if (title.isNotBlank() && uri.isNotBlank()) ResearchSource(title, uri) else null
                        }
                    }
                    if (excerpt.isNotBlank() && citationSources.isNotEmpty()) {
                        ResearchCitation(excerpt, citationSources)
                    } else null
                }
            }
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
            researchOverview = getString(getColumnIndexOrThrow("research_overview")),
            potentialActors = getString(getColumnIndexOrThrow("potential_actors")),
            sources = sources,
            citations = citations,
            investigationQuestions = readStringList("investigation_questions"),
            informationNeeds = readStringList("information_needs"),
            unresolvedQuestions = readStringList("unresolved_questions"),
            informationCollectionPlan = runCatching {
                CollectionPlanJson.decode(getString(getColumnIndexOrThrow("information_collection_plan")) ?: "")
            }.getOrNull(),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            updatedAt = getLong(getColumnIndexOrThrow("updated_at"))
        )
    }

    private fun Cursor.readStringList(column: String): List<String> = runCatching {
        val json = JSONArray(getString(getColumnIndexOrThrow(column)))
        (0 until json.length()).map { json.optString(it).trim() }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())
}

private class ResearchTaskDbHelper(context: Context) :
    SQLiteOpenHelper(context, "atlas_osint_research.db", null, 6) {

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
                research_overview TEXT NOT NULL DEFAULT '',
                potential_actors TEXT NOT NULL DEFAULT '',
                sources TEXT NOT NULL DEFAULT '[]',
                search_suggestions_html TEXT NOT NULL DEFAULT '',
                citations TEXT NOT NULL DEFAULT '[]',
                investigation_questions TEXT NOT NULL DEFAULT '[]',
                information_needs TEXT NOT NULL DEFAULT '[]',
                unresolved_questions TEXT NOT NULL DEFAULT '[]',
                information_collection_plan TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_research_tasks_updated_at ON research_tasks(updated_at)")
        db.execSQL("CREATE INDEX index_research_tasks_status ON research_tasks(status)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN research_overview TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN potential_actors TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN sources TEXT NOT NULL DEFAULT '[]'")
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN search_suggestions_html TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN citations TEXT NOT NULL DEFAULT '[]'")
        }
        if (oldVersion < 4) {
            // Remove Firebase Google Search entry-point HTML without rebuilding or dropping user task records.
            db.execSQL("UPDATE research_tasks SET search_suggestions_html = ''")
        }
        if (oldVersion < 5) {
            // Add second-stage planning fields without rebuilding or deleting existing research tasks.
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN investigation_questions TEXT NOT NULL DEFAULT '[]'")
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN information_needs TEXT NOT NULL DEFAULT '[]'")
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN unresolved_questions TEXT NOT NULL DEFAULT '[]'")
        }
        if (oldVersion < 6) {
            // Add the third-stage collection plan without rebuilding or deleting existing tasks.
            db.execSQL("ALTER TABLE research_tasks ADD COLUMN information_collection_plan TEXT NOT NULL DEFAULT ''")
        }
    }
}
