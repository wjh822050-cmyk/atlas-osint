package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.atlasosint.app.research.ResearchTask
import com.atlasosint.app.research.ResearchTaskDraft
import com.atlasosint.app.research.ResearchTaskParser
import com.atlasosint.app.research.ResearchQuestionDecomposer
import com.atlasosint.app.research.InvestigationPlan
import com.atlasosint.app.research.InformationCollectionPlan
import com.atlasosint.app.research.InformationCollectionPlanner
import com.atlasosint.app.research.CollectionWorkstream
import com.atlasosint.app.research.ResearchTaskRepository
import com.atlasosint.app.research.ResearchTaskStatus
import com.atlasosint.app.research.ResearchSource
import com.atlasosint.app.research.ResearchCitation
import com.atlasosint.app.research.CollectedMaterial
import com.atlasosint.app.research.CollectionSourceOutcome
import com.atlasosint.app.research.PublicInformationCollector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private enum class Screen { HOME, QUESTION, DRAFT, DETAIL, INVESTIGATION, COLLECTION_PLAN, COLLECTION, MATERIAL_DETAIL }

    private data class CollectionPlanEditor(
        val relatedQuestions: List<String>,
        val titleInput: EditText,
        val instructionsInput: EditText
    )

    private val io = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var repository: ResearchTaskRepository
    private lateinit var content: LinearLayout
    private var screen = Screen.HOME
    private var selectedTaskId: String? = null
    private var editingTask: ResearchTask? = null
    private var originalQuestion = ""
    private var saveButton: Button? = null
    private var saveInProgress = false
    private var draftGeneration = 0
    private var investigationSaveInProgress = false
    private var investigationTask: ResearchTask? = null
    private var investigationSaveButton: Button? = null
    private var collectionPlanTask: ResearchTask? = null
    private var collectionPlanEditors: List<CollectionPlanEditor> = emptyList()
    private lateinit var collectionPlanGeneralRulesInput: EditText
    private lateinit var collectionPlanExcludedSourcesInput: EditText
    private var collectionPlanSaveInProgress = false
    private var collectionPlanSaveButton: Button? = null
    private var collectionTask: ResearchTask? = null
    private var collectionMaterials: List<CollectedMaterial> = emptyList()
    private var collectionOutcomes: List<CollectionSourceOutcome> = emptyList()
    private var collectionRunInProgress = false
    private var collectionRunButton: Button? = null
    private var selectedMaterial: CollectedMaterial? = null

    private lateinit var investigationQuestionsInput: EditText
    private lateinit var informationNeedsInput: EditText
    private lateinit var unresolvedQuestionsInput: EditText
    private lateinit var questionInput: EditText
    private lateinit var titleInput: EditText
    private lateinit var objectInput: EditText
    private lateinit var topicsInput: EditText
    private lateinit var timeInput: EditText
    private lateinit var geographyInput: EditText
    private lateinit var coreQuestionsInput: EditText
    private lateinit var focusInput: EditText
    private lateinit var overviewInput: EditText
    private lateinit var actorsInput: EditText
    private var draftSources: List<ResearchSource> = emptyList()
    private var draftCitations: List<ResearchCitation> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ResearchTaskRepository(this)
        renderHome()
    }

    override fun onDestroy() {
        // Close the database on the same serial executor after any queued operation.
        io.execute { repository.close() }
        io.shutdown()
        super.onDestroy()
    }

    @Deprecated("Use AndroidX OnBackPressedDispatcher when adding AndroidX Activity")
    override fun onBackPressed() {
        when (screen) {
            Screen.HOME -> super.onBackPressed()
            Screen.QUESTION -> renderHome()
            Screen.DRAFT -> if (editingTask != null) showTaskDetail(editingTask!!.id) else renderQuestionInput()
            Screen.DETAIL -> renderHome()
            Screen.INVESTIGATION -> investigationTask?.let { showTaskDetail(it.id) } ?: renderHome()
            Screen.COLLECTION_PLAN -> collectionPlanTask?.let { showTaskDetail(it.id) } ?: renderHome()
            Screen.COLLECTION -> collectionTask?.let { showTaskDetail(it.id) } ?: renderHome()
            Screen.MATERIAL_DETAIL -> collectionTask?.let {
                renderCollectionScreen(it, collectionMaterials, collectionOutcomes)
            } ?: renderHome()
        }
    }

    private fun beginPage(title: String, subtitle: String, showBack: Boolean = true) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(244, 247, 251))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = rounded(Color.rgb(13, 30, 52), 0)
        }
        if (showBack) {
            val back = TextView(this).apply {
                text = "‹  返回"
                textSize = 14f
                setTextColor(Color.rgb(179, 205, 225))
                setPadding(0, 0, 0, dp(12))
                setOnClickListener { onBackPressed() }
            }
            header.addView(back)
        } else {
            addText(header, "ATLAS OSINT", 12f, Color.rgb(135, 186, 205), true)
        }
        addText(header, title, 23f, Color.WHITE, true)
        addText(header, subtitle, 13f, Color.rgb(204, 216, 229), false, top = 6)
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this).apply {
            clipToPadding = false
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun renderHome() {
        screen = Screen.HOME
        editingTask = null
        selectedTaskId = null
        saveButton = null
        beginPage("从研究问题开始", "提出问题，生成可编辑的研究框架；资料核实后再继续。", false)

        val intro = card()
        addText(intro, "情报需求与任务管理", 17f, ink(), true)
        addText(
            intro,
            "用自然语言描述你想弄清楚的事情。系统先根据问题整理研究对象、主题、时间范围、地理范围和核心问题；需要来源支持的事实会留待核实。",
            14f, muted(), false, top = 8
        )
        content.addView(intro, matchWrap())

        content.addView(actionButton("＋  新建研究任务", true) { renderQuestionInput() }, matchWrap(14))
        addSectionTitle("我的研究任务", "任务保存在本机，可离线查看")
        val loading = addText(content, "正在读取本地任务…", 13f, muted(), false, top = 8)

        io.execute {
            val tasks = runCatching { repository.getAll() }.getOrElse { emptyList() }
            mainHandler.post {
                if (isFinishing || isDestroyed || screen != Screen.HOME) return@post
                content.removeView(loading)
                if (tasks.isEmpty()) {
                    val empty = card()
                    addText(empty, "暂时还没有研究任务", 15f, ink(), true)
                    addText(empty, "点击上方按钮，输入第一个研究问题。", 13f, muted(), false, top = 5)
                    content.addView(empty, matchWrap(8))
                } else {
                    tasks.forEach { task ->
                        val item = card().apply {
                            isClickable = true
                            isFocusable = true
                            setOnClickListener { showTaskDetail(task.id) }
                        }
                        addText(item, task.title, 16f, ink(), true)
                        addText(item, task.researchObject + "  ·  " + task.topics, 12f, muted(), false, top = 7)
                        addText(item, task.status + "  ·  更新于 " + formatTime(task.updatedAt), 12f, accent(), true, top = 8)
                        addText(
                            item,
                            if (task.investigationQuestions.isEmpty()) "第二步：尚未拆解" else "第二步：已保存 " + task.investigationQuestions.size + " 项调查问题",
                            12f, muted(), false, top = 5
                        )
                        content.addView(item, matchWrap(9))
                    }
                }
            }
        }
    }

    private fun renderQuestionInput() {
        screen = Screen.QUESTION
        editingTask = null
        saveButton = null
        saveInProgress = false
        beginPage("提出研究问题", "先把问题整理成可编辑研究框架，再补充和核实公开资料。")
        addText(content, "研究问题", 15f, ink(), true)
        questionInput = editField(
            "例如：俄罗斯近期发生了什么重大变化？涉及哪些参与者？对周边国家有什么影响？",
            6
        )
        content.addView(questionInput, matchWrap(8))
        addText(
            content,
            "当前先根据问题文本生成本机基础框架，明确列出待确认事项。此步骤不会伪装成联网检索，也不会编造背景事实或来源。",
            12f, muted(), false, top = 8
        )
        content.addView(actionButton("生成基础研究框架", true) {
            val question = questionInput.text?.toString()?.trim().orEmpty()
            if (question.isBlank()) {
                questionInput.error = "请先输入研究问题"
            } else {
                val result = runCatching { ResearchTaskParser.parse(question) }
                result.onSuccess { draft -> renderDraft(draft, null) }
                    .onFailure { error ->
                        Toast.makeText(
                            this,
                            "框架生成失败：" + (error.message ?: "未知错误"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }, matchWrap(18))
    }

    private fun renderDraft(draft: ResearchTaskDraft, existing: ResearchTask?) {
        screen = Screen.DRAFT
        editingTask = existing
        originalQuestion = existing?.originalQuestion ?: draft.originalQuestion
        draftGeneration += 1
        saveInProgress = false
        saveButton = null
        draftSources = draft.sources
        draftCitations = draft.citations

        beginPage(
            if (existing == null) "审核研究框架" else "编辑研究任务",
            "框架可逐项修改后保存；没有公开来源支持的内容会明确标记为待核实。"
        )

        val notice = card()
        addText(
            notice,
            if (draft.sources.isNotEmpty()) "已附来源资料 · 请核对原文" else "本地基础框架 · 尚未联网核实",
            14f, accent(), true
        )
        addText(
            notice,
            "本地框架只依据输入问题进行初步识别，不代表已核实事实。请逐项补充资料；没有来源支持的背景、参与者和判断必须保持待确认。",
            12f, muted(), false, top = 6
        )
        content.addView(notice, matchWrap())

        addField("任务名称", "用于任务列表中识别这项研究", draft.title, Field.TITLE)
        addField("研究对象", "由本次检索识别的国家、地区、组织、人物、政策或事件", draft.researchObject, Field.OBJECT)
        addField("研究主题", "系统根据资料自动整理的主题", draft.topics, Field.TOPICS)
        addField("时间范围", "系统建议的明确日期范围，可自行修改", draft.timeRange, Field.TIME)
        addField("地理范围", "根据问题和资料自动识别的涉及地区", draft.geographicScope, Field.GEOGRAPHY)
        addField("初步背景梳理", "本次公开资料整理出的背景和主要进展", draft.researchOverview, Field.OVERVIEW, 5)
        addField("可能涉及的参与者", "相关国家、机构、组织或人物及其公开角色", draft.potentialActors, Field.ACTORS, 5)
        addField("需要回答的核心问题", "系统根据研究问题和资料生成；每行一个，可修改", draft.coreQuestions.joinToString("\n"), Field.QUESTIONS, 6)
        addField("研究重点与待核实事项", "记录证据缺口、来源分歧和需要进一步确认的内容", draft.researchFocus, Field.FOCUS, 4)

        addResearchSources(draft.sources, draft.citations)

        val source = card()
        addText(source, "原始研究问题（保留记录）", 13f, muted(), true)
        addText(source, originalQuestion, 14f, ink(), false, top = 7)
        content.addView(source, matchWrap(12))

        val save = actionButton(if (existing == null) "确认并保存研究任务" else "保存修改", true) {
            saveTask()
        }
        saveButton = save
        content.addView(save, matchWrap(18))
    }

    private enum class Field { TITLE, OBJECT, TOPICS, TIME, GEOGRAPHY, OVERVIEW, ACTORS, QUESTIONS, FOCUS }

    private fun addField(label: String, hint: String, value: String, field: Field, minLines: Int = 1) {
        addText(content, label, 14f, ink(), true, top = 14)
        val input = editField(hint, minLines)
        input.setText(value)
        when (field) {
            Field.TITLE -> titleInput = input
            Field.OBJECT -> objectInput = input
            Field.TOPICS -> topicsInput = input
            Field.TIME -> timeInput = input
            Field.GEOGRAPHY -> geographyInput = input
            Field.OVERVIEW -> overviewInput = input
            Field.ACTORS -> actorsInput = input
            Field.QUESTIONS -> coreQuestionsInput = input
            Field.FOCUS -> focusInput = input
        }
        content.addView(input, matchWrap(6))
    }

    private fun openResearchSource(source: ResearchSource) {
        val uri = Uri.parse(source.uri)
        if (uri.scheme == "https" || uri.scheme == "http") {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            }.onFailure {
                Toast.makeText(this, "无法打开来源链接", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addResearchSources(
        sources: List<ResearchSource>,
        citations: List<ResearchCitation>
    ) {
        if (citations.isNotEmpty()) {
            addSectionTitle("内容与来源对应", "每段联网检索内容都关联了支持它的网页来源。")
            citations.forEachIndexed { index, citation ->
                val item = card()
                addText(item, "检索内容片段 " + (index + 1), 12f, muted(), true)
                addText(item, citation.excerpt, 13f, ink(), false, top = 5)
                citation.sources.forEach { source ->
                    val link = addText(item, "来源：" + source.title, 12f, accent(), true, top = 5)
                    link.isClickable = true
                    link.setOnClickListener { openResearchSource(source) }
                }
                content.addView(item, matchWrap(6))
            }
        }

        addSectionTitle("公开资料来源", "联网来源接入后会在这里列出可打开核对的原始网页。")
        if (sources.isEmpty()) {
            val empty = card()
            addText(empty, "当前基础框架没有联网来源；请勿把本地识别结果当作已核实证据。", 13f, muted(), false)
            content.addView(empty, matchWrap(6))
        } else {
            sources.forEachIndexed { index, source ->
                val item = card()
                addText(item, (index + 1).toString() + ". " + source.title, 14f, ink(), true)
                addText(item, source.uri, 11f, muted(), false, top = 5)
                item.isClickable = true
                item.isFocusable = true
                item.setOnClickListener {
                    val uri = Uri.parse(source.uri)
                    if (uri.scheme == "https" || uri.scheme == "http") {
                        openResearchSource(source)
                    }
                }
                content.addView(item, matchWrap(6))
            }
        }

    }

    private fun saveTask() {
        if (saveInProgress) return
        val buttonForThisSave = saveButton
        val generation = draftGeneration
        val title = titleInput.text?.toString()?.trim().orEmpty()
        if (title.isBlank()) {
            titleInput.error = "请填写任务名称"
            return
        }
        if (originalQuestion.isBlank()) {
            Toast.makeText(this, "缺少原始研究问题，请返回重新输入", Toast.LENGTH_LONG).show()
            return
        }

        val now = System.currentTimeMillis()
        val old = editingTask
        val id = old?.id ?: UUID.randomUUID().toString()
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        val task = ResearchTask(
            id = id,
            taskNumber = old?.taskNumber ?: "ATLAS-" + dateStamp + "-" + id.take(6).uppercase(Locale.US),
            title = title,
            originalQuestion = originalQuestion,
            researchObject = objectInput.text?.toString()?.trim().orEmpty().ifBlank { "待确认研究对象" },
            topics = topicsInput.text?.toString()?.trim().orEmpty().ifBlank { "待确认研究主题" },
            timeRange = timeInput.text?.toString()?.trim().orEmpty().ifBlank { "未指定（待确认）" },
            geographicScope = geographyInput.text?.toString()?.trim().orEmpty().ifBlank { "待确认地理范围" },
            coreQuestions = coreQuestionsInput.text?.toString().orEmpty().lines()
                .map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            researchFocus = focusInput.text?.toString()?.trim().orEmpty(),
            status = old?.status ?: ResearchTaskStatus.NOT_STARTED,
            researchOverview = overviewInput.text?.toString()?.trim().orEmpty(),
            potentialActors = actorsInput.text?.toString()?.trim().orEmpty(),
            sources = draftSources,
            citations = draftCitations,
            investigationQuestions = old?.investigationQuestions ?: emptyList(),
            informationNeeds = old?.informationNeeds ?: emptyList(),
            unresolvedQuestions = old?.unresolvedQuestions ?: emptyList(),
            informationCollectionPlan = old?.informationCollectionPlan,
            createdAt = old?.createdAt ?: now,
            updatedAt = now
        )

        saveInProgress = true
        buttonForThisSave?.isEnabled = false
        io.execute {
            val result = runCatching {
                if (old == null) repository.insert(task) else repository.update(task)
                val saved = repository.getById(id)
                    ?: error("保存后未能从本地数据库读取该研究任务")
                check(saved == task) { "保存结果与编辑内容不一致，请重试" }
                saved
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (generation == draftGeneration) {
                    saveInProgress = false
                    if (saveButton === buttonForThisSave) saveButton?.isEnabled = true
                }
                if (result.isSuccess) {
                    Toast.makeText(this, if (old == null) "研究任务已保存并核对" else "修改已保存并核对", Toast.LENGTH_SHORT).show()
                    if (screen == Screen.DRAFT && generation == draftGeneration) {
                        showTaskDetail(id)
                    }
                } else {
                    Toast.makeText(this, "保存失败：" + (result.exceptionOrNull()?.message ?: "未知错误"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showTaskDetail(id: String) {
        selectedTaskId = id
        screen = Screen.DETAIL
        beginPage("研究任务详情", "查看已确认的研究需求及任务状态")
        val loading = addText(content, "正在读取任务…", 13f, muted(), false)
        io.execute {
            val task = runCatching { repository.getById(id) }.getOrNull()
            mainHandler.post {
                if (isFinishing || isDestroyed || selectedTaskId != id || screen != Screen.DETAIL) return@post
                content.removeView(loading)
                if (task == null) {
                    addText(content, "任务不存在或已删除。", 14f, muted(), false)
                    content.addView(actionButton("返回任务列表", false) { renderHome() }, matchWrap(12))
                } else {
                    renderTaskDetail(task)
                }
            }
        }
    }

    private fun renderTaskDetail(task: ResearchTask) {
        addText(content, task.title, 20f, ink(), true)
        addText(content, task.taskNumber + "  ·  " + task.status, 12f, accent(), true, top = 7)
        addDetailCard("原始研究问题", task.originalQuestion)
        addDetailCard("研究对象", task.researchObject)
        addDetailCard("研究主题", task.topics)
        addDetailCard("时间范围", task.timeRange)
        addDetailCard("地理范围", task.geographicScope)
        addDetailCard("初步背景梳理", task.researchOverview.ifBlank { "暂无" })
        addDetailCard("可能涉及的参与者", task.potentialActors.ifBlank { "待确认" })
        addDetailCard("需要回答的问题", task.coreQuestions.joinToString("\n").ifBlank { "尚未填写" })
        addDetailCard("研究重点与待核实事项", task.researchFocus.ifBlank { "未填写" })
        addDetailCard("第二步：调查问题清单", task.investigationQuestions.joinToString("\n").ifBlank { "尚未拆解；可从下方进入第二步。" })
        addDetailCard("第二步：信息需求", task.informationNeeds.joinToString("\n").ifBlank { "尚未形成信息需求清单。" })
        addDetailCard("第二步：未知与待核实问题", task.unresolvedQuestions.joinToString("\n").ifBlank { "尚未整理。" })
        addDetailCard(
            "第三步：信息搜集计划",
            task.informationCollectionPlan?.let { "已保存 " + it.workstreams.size + " 个针对性搜集方向" } ?: "尚未制定；完成第二步后即可生成。"
        )
        addResearchSources(task.sources, task.citations)
        addDetailCard("创建时间", formatTime(task.createdAt))
        addDetailCard("最后更新", formatTime(task.updatedAt))

        content.addView(actionButton("编辑研究任务", true) {
            val draft = ResearchTaskDraft(
                title = task.title,
                originalQuestion = task.originalQuestion,
                researchObject = task.researchObject,
                topics = task.topics,
                timeRange = task.timeRange,
                geographicScope = task.geographicScope,
                coreQuestions = task.coreQuestions,
                researchFocus = task.researchFocus,
                researchOverview = task.researchOverview,
                potentialActors = task.potentialActors,
                sources = task.sources,
                citations = task.citations
            )
            renderDraft(draft, task)
        }, matchWrap(12))

        content.addView(actionButton(
            if (task.investigationQuestions.isEmpty()) "开始第二步：研究问题拆解" else "查看／修改第二步：研究问题拆解",
            true
        ) {
            openInvestigationPlan(task)
        }, matchWrap(8))

        if (task.investigationQuestions.isNotEmpty() && task.informationNeeds.isNotEmpty()) {
            content.addView(actionButton(
                if (task.informationCollectionPlan == null) "开始第三步：制定信息搜集计划" else "查看／修改第三步：信息搜集计划",
                true
            ) {
                openCollectionPlan(task)
            }, matchWrap(8))
        } else {
            content.addView(actionButton("先完成第二步，再制定信息搜集计划", false) {
                Toast.makeText(this, "请先保存第二步的调查问题和信息需求", Toast.LENGTH_SHORT).show()
                openInvestigationPlan(task)
            }, matchWrap(8))
        }

        if (task.informationCollectionPlan != null) {
            content.addView(actionButton(
                "开始／查看第四步：实际信息采集与原始资料库",
                true
            ) {
                openCollection(task)
            }, matchWrap(8))
        } else {
            content.addView(actionButton("先完成第三步，再开始实际信息采集", false) {
                Toast.makeText(this, "请先完成并保存第三步的信息搜集计划", Toast.LENGTH_SHORT).show()
                openCollectionPlan(task)
            }, matchWrap(8))
        }

        if (task.status != ResearchTaskStatus.IN_PROGRESS) {
            content.addView(actionButton("标记为进行中", false) {
                updateStatus(task, ResearchTaskStatus.IN_PROGRESS)
            }, matchWrap(8))
        }
        if (task.status != ResearchTaskStatus.COMPLETED) {
            content.addView(actionButton("标记为已完成", false) {
                updateStatus(task, ResearchTaskStatus.COMPLETED)
            }, matchWrap(8))
        }
        if (task.status != ResearchTaskStatus.NOT_STARTED) {
            content.addView(actionButton("恢复为待开始", false) {
                updateStatus(task, ResearchTaskStatus.NOT_STARTED)
            }, matchWrap(8))
        }
        content.addView(actionButton("删除研究任务", false, danger = true) {
            AlertDialog.Builder(this)
                .setTitle("删除研究任务")
                .setMessage("删除后，这份本机任务记录将无法从应用内恢复。确定删除吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除") { _, _ ->
                    io.execute {
                        val result = runCatching { repository.delete(task.id) }
                        mainHandler.post {
                            if (!isFinishing && !isDestroyed) {
                                if (result.isSuccess) {
                                    Toast.makeText(this, "任务已删除", Toast.LENGTH_SHORT).show()
                                    renderHome()
                                } else {
                                    Toast.makeText(this, "删除失败", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
                .show()
        }, matchWrap(8))
    }

    private fun openInvestigationPlan(task: ResearchTask) {
        val plan = if (task.investigationQuestions.isEmpty() &&
            task.informationNeeds.isEmpty() && task.unresolvedQuestions.isEmpty()
        ) {
            ResearchQuestionDecomposer.decompose(task)
        } else {
            InvestigationPlan(
                investigationQuestions = task.investigationQuestions,
                informationNeeds = task.informationNeeds,
                unresolvedQuestions = task.unresolvedQuestions
            )
        }
        renderInvestigationPlan(task, plan)
    }

    private fun renderInvestigationPlan(task: ResearchTask, plan: InvestigationPlan) {
        screen = Screen.INVESTIGATION
        selectedTaskId = task.id
        investigationTask = task
        investigationSaveInProgress = false
        investigationSaveButton = null
        beginPage("第二步：研究问题拆解", "承接第一步已保存的研究任务，把大问题拆成可调查的小问题和具体信息需求。")

        val context = card()
        addText(context, "承接第一步的研究任务", 14f, accent(), true)
        addText(context, task.title, 16f, ink(), true, top = 7)
        addText(context, "研究对象：" + task.researchObject, 13f, muted(), false, top = 6)
        addText(context, "主题：" + task.topics + "；时间：" + task.timeRange, 13f, muted(), false, top = 4)
        addText(context, "地区：" + task.geographicScope, 13f, muted(), false, top = 4)
        addText(context, "原始问题：" + task.originalQuestion, 13f, ink(), false, top = 7)
        content.addView(context, matchWrap())

        val notice = card()
        addText(notice, "可编辑的调查计划草案", 14f, accent(), true)
        addText(
            notice,
            "本步骤依据第一步已保存的研究对象、主题、范围和核心问题生成调查方向。它只负责规划要查什么，不代表已经检索到证据或核实事实；每一项可以修改，保存后仍属于同一份研究任务。",
            12f, muted(), false, top = 6
        )
        content.addView(notice, matchWrap(8))

        addText(content, "一、调查问题清单", 16f, ink(), true, top = 16)
        addText(content, "每行一个小问题。覆盖事件经过、时间线、参与者、各方表态、独立证据、影响、矛盾和未知信息。", 12f, muted(), false, top = 4)
        investigationQuestionsInput = editField("每行一个可以调查和回答的问题", 10)
        investigationQuestionsInput.setText(plan.investigationQuestions.joinToString("\n"))
        content.addView(investigationQuestionsInput, matchWrap(7))

        addText(content, "二、信息需求", 16f, ink(), true, top = 18)
        addText(content, "说明为了回答调查问题，具体需要收集哪些材料、数据和来源元数据。", 12f, muted(), false, top = 4)
        informationNeedsInput = editField("每行一项需要收集的资料或数据", 9)
        informationNeedsInput.setText(plan.informationNeeds.joinToString("\n"))
        content.addView(informationNeedsInput, matchWrap(7))

        addText(content, "三、未知信息与待核实事项", 16f, ink(), true, top = 18)
        addText(content, "保留目前无法回答的问题、证据缺口和可能存在的矛盾，不用猜测填补。", 12f, muted(), false, top = 4)
        unresolvedQuestionsInput = editField("每行一项未知信息或待核实事项", 7)
        unresolvedQuestionsInput.setText(plan.unresolvedQuestions.joinToString("\n"))
        content.addView(unresolvedQuestionsInput, matchWrap(7))

        val save = actionButton("保存第二步：调查问题清单与信息需求", true) {
            saveInvestigationPlan(task)
        }
        investigationSaveButton = save
        content.addView(save, matchWrap(18))
    }

    private fun saveInvestigationPlan(task: ResearchTask) {
        if (investigationSaveInProgress) return
        val questions = investigationQuestionsInput.text?.toString().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val needs = informationNeedsInput.text?.toString().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val unresolved = unresolvedQuestionsInput.text?.toString().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()

        if (questions.isEmpty()) {
            investigationQuestionsInput.error = "至少保留一个可调查的小问题"
            return
        }
        if (needs.isEmpty()) {
            informationNeedsInput.error = "至少填写一项具体信息需求"
            return
        }

        val investigationChanged = questions != task.investigationQuestions ||
            needs != task.informationNeeds || unresolved != task.unresolvedQuestions
        val thirdStagePlanInvalidated = investigationChanged && task.informationCollectionPlan != null

        investigationSaveInProgress = true
        investigationSaveButton?.isEnabled = false
        io.execute {
            val result = runCatching {
                val updated = task.copy(
                    investigationQuestions = questions,
                    informationNeeds = needs,
                    unresolvedQuestions = unresolved,
                    informationCollectionPlan = if (investigationChanged) null else task.informationCollectionPlan,
                    updatedAt = System.currentTimeMillis()
                )
                repository.update(updated)
                val saved = repository.getById(task.id)
                    ?: error("保存后未能从本地数据库读取研究任务")
                check(saved == updated) { "第二步保存结果与输入内容不一致，请重试" }
                saved
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                investigationSaveInProgress = false
                investigationSaveButton?.isEnabled = true
                if (result.isSuccess) {
                    val message = if (thirdStagePlanInvalidated) {
                        "第二步已更新；第三步计划已重置，请重新制定"
                    } else {
                        "第二步调查计划已保存并核对"
                    }
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    showTaskDetail(task.id)
                } else {
                    Toast.makeText(
                        this,
                        "第二步保存失败：" + (result.exceptionOrNull()?.message ?: "未知错误"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun openCollectionPlan(task: ResearchTask) {
        if (task.investigationQuestions.isEmpty() || task.informationNeeds.isEmpty()) {
            Toast.makeText(this, "请先完成并保存第二步", Toast.LENGTH_SHORT).show()
            openInvestigationPlan(task)
            return
        }
        val plan = task.informationCollectionPlan?.takeIf { it.workstreams.isNotEmpty() }
            ?: InformationCollectionPlanner.plan(task)
        renderCollectionPlan(task, plan)
    }

    private fun renderCollectionPlan(task: ResearchTask, plan: InformationCollectionPlan) {
        screen = Screen.COLLECTION_PLAN
        selectedTaskId = task.id
        collectionPlanTask = task
        collectionPlanSaveInProgress = false
        collectionPlanSaveButton = null
        collectionPlanEditors = emptyList()
        beginPage(
            "第三步：制定信息搜集计划",
            "根据第二步的调查问题，选择真正相关的公开信息渠道。"
        )

        val context = card()
        addText(context, "承接第二步的调查计划", 14f, accent(), true)
        addText(context, task.title, 16f, ink(), true, top = 7)
        addText(context, "研究主题：" + task.topics, 13f, muted(), false, top = 5)
        addText(context, "时间范围：" + task.timeRange + "；地理范围：" + task.geographicScope, 13f, muted(), false, top = 4)
        content.addView(context, matchWrap())

        val notice = card()
        addText(notice, "来源选择计划草案 · 尚未开始联网搜集", 14f, accent(), true)
        addText(
            notice,
            "本步骤只决定每项调查问题应该使用什么来源、收集什么材料以及如何核验；不会声称已经找到资料。系统按问题类型和研究主题生成初稿，不会把所有来源类别一股脑儿检索。你可以逐项修改后保存。",
            12f, muted(), false, top = 6
        )
        content.addView(notice, matchWrap(8))

        val editors = mutableListOf<CollectionPlanEditor>()
        plan.workstreams.forEachIndexed { index, workstream ->
            val item = card()
            addText(item, "搜集方向 " + (index + 1), 12f, muted(), true)
            addText(item, "对应调查类别", 12f, muted(), false, top = 7)
            val titleInput = editField("搜集方向名称", 1)
            titleInput.setText(workstream.title)
            item.addView(titleInput, matchWrap(5))

            addText(item, "关联的第二步调查问题", 12f, muted(), true, top = 9)
            addText(
                item,
                workstream.relatedQuestions.joinToString("\n").ifBlank { "未关联具体问题，请编辑补充。" },
                13f, ink(), false, top = 4
            )

            addText(item, "优先渠道、辅助渠道、搜集重点与交叉核验方法", 12f, muted(), true, top = 10)
            val instructionsInput = editField(
                "填写优先渠道、辅助渠道、搜集重点和交叉核验方法",
                8
            )
            instructionsInput.setText(workstream.instructions)
            item.addView(instructionsInput, matchWrap(5))
            content.addView(item, matchWrap(10))
            editors += CollectionPlanEditor(
                relatedQuestions = workstream.relatedQuestions,
                titleInput = titleInput,
                instructionsInput = instructionsInput
            )
        }
        collectionPlanEditors = editors

        addText(content, "通用搜集规则", 16f, ink(), true, top = 18)
        addText(content, "适用于本研究任务所有搜集方向的记录和核验要求。", 12f, muted(), false, top = 4)
        collectionPlanGeneralRulesInput = editField("每行一条规则", 7)
        collectionPlanGeneralRulesInput.setText(plan.generalRules.joinToString("\n"))
        content.addView(collectionPlanGeneralRulesInput, matchWrap(6))

        addText(content, "不纳入的来源", 16f, ink(), true, top = 18)
        addText(content, "明确排除无关、重复或不合规来源，避免无效搜集。", 12f, muted(), false, top = 4)
        collectionPlanExcludedSourcesInput = editField("每行一项排除规则", 5)
        collectionPlanExcludedSourcesInput.setText(plan.excludedSources.joinToString("\n"))
        content.addView(collectionPlanExcludedSourcesInput, matchWrap(6))

        val save = actionButton("保存第三步：信息搜集计划", true) {
            saveCollectionPlan(task)
        }
        collectionPlanSaveButton = save
        content.addView(save, matchWrap(18))
    }

    private fun saveCollectionPlan(task: ResearchTask) {
        if (collectionPlanSaveInProgress) return
        val workstreams = collectionPlanEditors.mapNotNull { editor ->
            val title = editor.titleInput.text?.toString()?.trim().orEmpty()
            val instructions = editor.instructionsInput.text?.toString()?.trim().orEmpty()
            if (title.isBlank() || instructions.isBlank()) null
            else CollectionWorkstream(
                title = title,
                relatedQuestions = editor.relatedQuestions,
                instructions = instructions
            )
        }
        if (workstreams.isEmpty()) {
            Toast.makeText(this, "至少保留一个完整的搜集方向", Toast.LENGTH_LONG).show()
            return
        }

        val generalRules = collectionPlanGeneralRulesInput.text?.toString().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val excludedSources = collectionPlanExcludedSourcesInput.text?.toString().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val plan = InformationCollectionPlan(workstreams, generalRules, excludedSources)

        collectionPlanSaveInProgress = true
        collectionPlanSaveButton?.isEnabled = false
        io.execute {
            val result = runCatching {
                val updated = task.copy(
                    informationCollectionPlan = plan,
                    updatedAt = System.currentTimeMillis()
                )
                repository.update(updated)
                val saved = repository.getById(task.id)
                    ?: error("保存后未能从本地数据库读取研究任务")
                check(saved == updated) { "第三步保存结果与输入内容不一致，请重试" }
                saved
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                collectionPlanSaveInProgress = false
                collectionPlanSaveButton?.isEnabled = true
                if (result.isSuccess) {
                    Toast.makeText(this, "第三步信息搜集计划已保存并核对", Toast.LENGTH_SHORT).show()
                    showTaskDetail(task.id)
                } else {
                    Toast.makeText(
                        this,
                        "第三步保存失败：" + (result.exceptionOrNull()?.message ?: "未知错误"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }


    private fun openCollection(task: ResearchTask) {
        if (task.informationCollectionPlan == null || task.informationCollectionPlan.workstreams.isEmpty()) {
            Toast.makeText(this, "请先完成并保存第三步的信息搜集计划", Toast.LENGTH_SHORT).show()
            openCollectionPlan(task)
            return
        }
        collectionTask = task
        selectedTaskId = task.id
        collectionRunButton = null
        io.execute {
            val materials = runCatching { repository.getCollectedMaterials(task.id) }.getOrDefault(emptyList())
            mainHandler.post {
                if (isFinishing || isDestroyed || collectionTask?.id != task.id) return@post
                renderCollectionScreen(task, materials, collectionOutcomes)
            }
        }
    }

    private fun renderCollectionScreen(
        task: ResearchTask,
        materials: List<CollectedMaterial>,
        outcomes: List<CollectionSourceOutcome>
    ) {
        screen = Screen.COLLECTION
        collectionTask = task
        collectionMaterials = materials
        collectionOutcomes = outcomes
        collectionRunButton = null
        beginPage(
            "第四步：实际信息采集",
            "按照已保存的第三步计划，分别访问公开 RSS 和免密 API，并把原始记录保存在本机。"
        )

        val context = card()
        addText(context, "当前研究任务", 13f, accent(), true)
        addText(context, task.title, 16f, ink(), true, top = 6)
        addText(context, "研究对象：" + task.researchObject, 12f, muted(), false, top = 5)
        addText(context, "研究主题：" + task.topics + "；范围：" + task.timeRange + "；" + task.geographicScope, 12f, muted(), false, top = 4)
        content.addView(context, matchWrap())

        val notice = card()
        addText(notice, "采集规则", 14f, accent(), true)
        addText(
            notice,
            "各来源独立执行，最多 4 个来源并行；单个渠道失败不会终止其他渠道。系统保留原始链接、发布机构、发布时间、可获得的作者、原始 RSS 条目或 API JSON、采集时间及内容哈希。只有来源明确提供事件时间时才填写；没有提供就标记为未提供，不用发布时间替代。RSS 保存的是 feed 返回的原始条目/摘要，不代表已取得网页全文。",
            12f, muted(), false, top = 6
        )
        content.addView(notice, matchWrap(8))

        val plan = task.informationCollectionPlan
        if (plan != null) {
            addSectionTitle("本次启用的搜集方向", "来源按每个方向的第三步计划自动选择。")
            plan.workstreams.forEachIndexed { index, stream ->
                val item = card()
                addText(item, (index + 1).toString() + ". " + stream.title, 14f, ink(), true)
                addText(item, "关联问题：" + stream.relatedQuestions.joinToString("；"), 12f, muted(), false, top = 5)
                addText(item, stream.instructions, 12f, muted(), false, top = 6)
                content.addView(item, matchWrap(6))
            }
        }

        addSectionTitle("渠道执行情况", "这里分别显示每个来源的成功、无匹配结果、未接入或失败状态。")
        if (outcomes.isEmpty()) {
            val waiting = card()
            addText(waiting, "尚未运行采集", 13f, muted(), false)
            content.addView(waiting, matchWrap(6))
        } else {
            outcomes.forEach { outcome ->
                val item = card()
                addText(item, outcome.sourceName, 14f, ink(), true)
                addText(item, outcome.channel, 11f, accent(), true, top = 4)
                if (outcome.endpoint.isNotBlank()) {
                    addText(item, outcome.endpoint, 11f, muted(), false, top = 4)
                }
                addText(item, "关联方向：" + outcome.relatedWorkstreams.joinToString("、").ifBlank { "本地执行" }, 11f, muted(), false, top = 4)
                addText(item, "取得记录：" + outcome.itemCount + " 条", 12f, ink(), true, top = 5)
                addText(item, outcome.message, 12f, muted(), false, top = 4)
                content.addView(item, matchWrap(6))
            }
        }

        val collectButton = actionButton(
            if (collectionRunInProgress) "正在并行采集…" else "开始／再次执行第四步采集",
            true
        ) {
            runCollection(task)
        }
        collectButton.isEnabled = !collectionRunInProgress
        collectionRunButton = collectButton
        content.addView(collectButton, matchWrap(16))

        addSectionTitle("本机原始资料库", "已保存 " + materials.size + " 条资料；数据保存在此研究任务对应的本地 SQLite 数据库中。")
        if (materials.isEmpty()) {
            val empty = card()
            addText(empty, "暂时没有采集资料", 14f, ink(), true)
            addText(empty, "运行上方采集后，成功取得的记录会显示在这里。", 12f, muted(), false, top = 5)
            content.addView(empty, matchWrap(6))
        } else {
            materials.forEachIndexed { index, material ->
                val item = card()
                addText(item, (index + 1).toString() + ". " + material.title, 14f, ink(), true)
                addText(item, material.sourceName + " · " + material.publisher, 11f, accent(), true, top = 5)
                addText(item, "发布时间：" + material.publishedAt.orEmpty().ifBlank { "来源未提供" }, 11f, muted(), false, top = 4)
                addText(item, "事件发生时间：" + material.eventTime.orEmpty().ifBlank { "来源未提供" }, 11f, muted(), false, top = 3)
                addText(item, "采集时间：" + formatTime(material.collectedAt), 11f, muted(), false, top = 3)
                val preview = material.rawContent.trim().take(220)
                if (preview.isNotBlank()) addText(item, preview, 12f, ink(), false, top = 6)
                item.isClickable = true
                item.isFocusable = true
                item.setOnClickListener { showCollectedMaterial(material) }
                content.addView(item, matchWrap(7))
            }
        }

        content.addView(actionButton("返回研究任务详情", false) {
            showTaskDetail(task.id)
        }, matchWrap(16))
    }

    private fun runCollection(task: ResearchTask) {
        if (collectionRunInProgress) return
        collectionRunInProgress = true
        collectionRunButton?.isEnabled = false
        collectionRunButton?.text = "正在并行采集…"

        io.execute {
            val result = runCatching {
                val batch = PublicInformationCollector.collect(task)
                repository.insertCollectedMaterials(batch.materials)
                val savedMaterials = repository.getCollectedMaterials(task.id)
                Triple(batch, savedMaterials, batch.materials.size)
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                collectionRunInProgress = false
                if (result.isSuccess) {
                    val (batch, savedMaterials, fetchedCount) = result.getOrThrow()
                    val previousCount = collectionMaterials.size
                    collectionMaterials = savedMaterials
                    collectionOutcomes = batch.outcomes
                    if (screen == Screen.COLLECTION && collectionTask?.id == task.id) {
                        renderCollectionScreen(task, savedMaterials, batch.outcomes)
                    }
                    val newCount = (savedMaterials.size - previousCount).coerceAtLeast(0)
                    Toast.makeText(
                        this,
                        "采集完成：本轮取得 $fetchedCount 条，资料库现有 ${savedMaterials.size} 条（新增约 $newCount 条）",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val error = result.exceptionOrNull()?.message ?: "未知错误"
                    val failure = CollectionSourceOutcome(
                        "database_save", "本地资料库保存", "SQLite", "",
                        emptyList(), 0, "采集结果保存失败：$error"
                    )
                    collectionOutcomes = listOf(failure)
                    val saved = runCatching { repository.getCollectedMaterials(task.id) }.getOrDefault(collectionMaterials)
                    collectionMaterials = saved
                    if (screen == Screen.COLLECTION && collectionTask?.id == task.id) {
                        renderCollectionScreen(task, saved, collectionOutcomes)
                    }
                    Toast.makeText(this, "第四步执行失败：$error", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showCollectedMaterial(material: CollectedMaterial) {
        selectedMaterial = material
        screen = Screen.MATERIAL_DETAIL
        beginPage("原始资料详情", "保留来源原始记录及其采集元数据；请通过原始链接核对。")
        addDetailCard("资料标题", material.title)
        addDetailCard("来源名称", material.sourceName)
        addDetailCard("发布机构", material.publisher.ifBlank { "来源未提供" })
        addDetailCard("来源渠道", material.channel)
        addDetailCard("关联搜集方向", material.relatedWorkstreams.joinToString("、").ifBlank { "未关联" })
        addDetailCard("关联调查问题", material.relatedQuestions.joinToString("\n").ifBlank { "未关联" })
        addDetailCard("原始链接", material.originalUrl)
        addDetailCard("来源接口／Feed", material.sourceEndpoint)
        addDetailCard("发布时间", material.publishedAt ?: "来源未提供")
        addDetailCard("事件发生时间", material.eventTime ?: "来源未提供；没有用发布时间替代")
        addDetailCard("作者", material.author ?: "来源未提供")
        addDetailCard("采集时间", formatTime(material.collectedAt))
        addDetailCard("采集时的检索内容", material.queryUsed)
        addDetailCard("原始内容／摘要", material.rawContent.ifBlank { "来源未提供正文或摘要；原始响应记录仍已保存。" })
        addDetailCard("原始数据记录", material.rawPayload)
        addDetailCard("SHA-256 内容标识", material.contentHash)

        if (material.originalUrl.startsWith("https://") || material.originalUrl.startsWith("http://")) {
            content.addView(actionButton("打开原始来源网页", true) {
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(material.originalUrl)))
                }.onFailure {
                    Toast.makeText(this, "无法打开原始来源链接", Toast.LENGTH_SHORT).show()
                }
            }, matchWrap(12))
        }
        content.addView(actionButton("返回第四步资料库", false) {
            collectionTask?.let { renderCollectionScreen(it, collectionMaterials, collectionOutcomes) }
                ?: renderHome()
        }, matchWrap(8))
    }

    private fun updateStatus(task: ResearchTask, status: String) {
        io.execute {
            val result = runCatching {
                repository.update(task.copy(status = status, updatedAt = System.currentTimeMillis()))
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (result.isSuccess) showTaskDetail(task.id)
                else Toast.makeText(this, "状态更新失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun addDetailCard(label: String, value: String) {
        val item = card()
        addText(item, label, 12f, muted(), true)
        addText(item, value, 14f, ink(), false, top = 6)
        content.addView(item, matchWrap(8))
    }

    private fun addSectionTitle(title: String, description: String) {
        addText(content, title, 18f, ink(), true, top = 22)
        addText(content, description, 12f, muted(), false, top = 4)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = rounded(Color.WHITE, 14)
        elevation = dp(1).toFloat()
    }

    private fun editField(hintText: String, lines: Int): EditText = EditText(this).apply {
        hint = hintText
        textSize = 14f
        setTextColor(ink())
        setHintTextColor(Color.rgb(139, 151, 166))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = rounded(Color.WHITE, 10)
        minLines = lines
        maxLines = if (lines == 1) 3 else 10
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        gravity = Gravity.TOP or Gravity.START
    }

    private fun actionButton(
        label: String,
        primary: Boolean,
        danger: Boolean = false,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(if (primary) Color.WHITE else if (danger) Color.rgb(176, 55, 55) else Color.rgb(30, 55, 80))
        background = rounded(
            when {
                primary -> Color.rgb(14, 116, 113)
                danger -> Color.rgb(255, 242, 242)
                else -> Color.rgb(232, 239, 246)
            }, 10
        )
        setPadding(dp(12), dp(5), dp(12), dp(5))
        setOnClickListener { onClick() }
    }

    private fun addText(
        parent: LinearLayout,
        value: String,
        size: Float,
        color: Int,
        bold: Boolean,
        top: Int = 0
    ): TextView {
        val view = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, if (top > 0) dp(top) else 0, 0, 0)
            includeFontPadding = true
        }
        parent.addView(view, LinearLayout.LayoutParams(-1, -2))
        return view
    }

    private fun matchWrap(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply {
            if (top > 0) topMargin = dp(top)
        }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun ink(): Int = Color.rgb(25, 39, 57)
    private fun muted(): Int = Color.rgb(101, 116, 134)
    private fun accent(): Int = Color.rgb(14, 116, 113)

    private fun formatTime(value: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(value))
}
