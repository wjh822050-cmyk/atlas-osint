package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Html
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import com.atlasosint.app.data.ResearchQuestion
import com.atlasosint.app.data.ResearchTask
import com.atlasosint.app.data.ResearchTaskRepository
import com.atlasosint.app.data.ResearchSourcePlanItem
import com.atlasosint.app.research.ResearchQuestionDecomposer
import com.atlasosint.app.research.ResearchSourcePlanGenerator
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var repository: ResearchTaskRepository
    private lateinit var objectiveInput: EditText
    private lateinit var createButton: Button
    private lateinit var statusView: TextView
    private lateinit var tasksContainer: LinearLayout
    private var selectedTask: ResearchTask? = null
    private var showingQuestions = false
    private var showingSourcePlan = false
    private var showingFeeds = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ResearchTaskRepository(applicationContext)
        scheduleFeedRefresh()
        showHome()
    }

    private fun showHome() {
        selectedTask = null
        showingQuestions = false
        showingSourcePlan = false
        showingFeeds = false
        setContentView(createContentView())
        loadTasks()
    }

    private fun createContentView(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }

        content.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "输入一个明确的调查目标，开始一次定向公开信息调查。"
            textSize = 16f
            setPadding(0, dp(12), 0, dp(20))
        })
        content.addView(Button(this).apply {
            text = "X 公开时间线订阅（@sentdefender / @Osinttechnical）"
            setOnClickListener { openFeeds() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(18) })

        content.addView(TextView(this).apply {
            text = "调查目标"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        })

        objectiveInput = EditText(this).apply {
            hint = "例如：调查某国近期军事部署变化及其背景"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        content.addView(objectiveInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        createButton = Button(this).apply {
            text = "创建调查任务"
            setOnClickListener { createTask() }
        }
        content.addView(createButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        statusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(8), 0, dp(20))
        }
        content.addView(statusView)
        content.addView(TextView(this).apply {
            text = "调查任务"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
        })
        tasksContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        content.addView(tasksContainer)
        return ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
    }


    private fun scheduleFeedRefresh() {
        val scheduler = getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val job = JobInfo.Builder(
            FeedRefreshJobService.JOB_ID,
            ComponentName(this, FeedRefreshJobService::class.java)
        ).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(15 * 60 * 1000L)
            .build()
        scheduler.schedule(job)
    }

    private fun openFeeds() {
        showingFeeds = true
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回主界面"
            setOnClickListener { showHome() }
        })
        content.addView(TextView(this).apply {
            text = "X 公开时间线"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(8))
        })
        content.addView(TextView(this).apply {
            text = "通过 RSSHub 读取访客可见的公开帖子。每个账号独立保存，两个订阅实例自动故障切换；后台由系统定期刷新。"
            textSize = 13f
            setPadding(0, 0, 0, dp(12))
        })
        val feedStatus = TextView(this).apply {
            textSize = 13f
            text = "正在读取本地内容…"
        }
        content.addView(feedStatus)
        val feedItems = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(feedItems)
        val refreshButton = Button(this).apply {
            text = "立即更新两个账号"
            setOnClickListener {
                refreshButton.isEnabled = false
                feedStatus.text = "正在更新两个公开时间线…"
                ioExecutor.execute {
                    val results = FeedRepository.refreshAll(applicationContext)
                    runOnUiThread {
                        if (isFinishing || isDestroyed || !showingFeeds) return@runOnUiThread
                        refreshButton.isEnabled = true
                        renderFeedItems(feedItems, feedStatus)
                        val summary = results.joinToString("；") { (account, result) ->
                            if (result.success) "@${account.handle} 新增 ${result.added} 条"
                            else "@${account.handle} 失败：${result.message}"
                        }
                        feedStatus.text = summary
                    }
                }
            }
        }
        content.addView(refreshButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12); bottomMargin = dp(12) })

                    }
                }
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12); bottomMargin = dp(12) })
        renderFeedItems(feedItems, feedStatus)
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun renderFeedItems(container: LinearLayout, status: TextView) {
        container.removeAllViews()
        val all = FeedRepository.readAllSaved(this)
        status.text = if (all.isEmpty()) "暂无已保存帖子。点击“立即更新两个账号”开始采集。"
            else "本地已保存 ${all.size} 条帖子"
        FeedRepository.accounts.forEach { account ->
            container.addView(TextView(this).apply {
                text = "@${account.handle}"
                textSize = 19f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(18), 0, dp(8))
            })
            val items = all.filter { it.account.equals(account.handle, ignoreCase = true) }
            if (items.isEmpty()) {
                container.addView(TextView(this).apply {
                    text = "暂无内容"
                    textSize = 14f
                    setPadding(0, 0, 0, dp(8))
                })
            }
            items.forEach { item ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    background = roundedBackground(0xFFF2F4F7.toInt())
                    isClickable = item.link.startsWith("https://") || item.link.startsWith("http://")
                    isFocusable = true
                    setOnClickListener {
                        if (item.link.startsWith("https://") || item.link.startsWith("http://")) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) }
                        }
                    }
                }
                card.addView(TextView(this).apply {
                    text = item.title.ifBlank { "(无标题)" }
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                })
                val date = if (item.publishedAt > 0L)
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt))
                else "时间未知"
                card.addView(TextView(this).apply {
                    text = "$date · 原文链接"
                    textSize = 12f
                    setPadding(0, dp(6), 0, dp(6))
                })
                val summary = Html.fromHtml(item.description, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                if (summary.isNotBlank()) card.addView(TextView(this).apply {
                    text = summary
                    textSize = 14f
                    maxLines = 8
                })
                container.addView(card, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) })
            }
        }
    }

    private fun createTask() {
        val objective = objectiveInput.text.toString().trim()
        if (objective.isBlank()) {
            objectiveInput.error = "请先输入调查目标"
            objectiveInput.requestFocus()
            return
        }
        createButton.isEnabled = false
        statusView.text = "正在创建调查任务…"
        ioExecutor.execute {
            try {
                repository.create(objective)
                val tasks = repository.getAll()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    objectiveInput.text.clear()
                    objectiveInput.error = null
                    createButton.isEnabled = true
                    statusView.text = "调查任务已创建"
                    renderTasks(tasks)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    createButton.isEnabled = true
                    statusView.text = "创建失败：${error.message ?: "未知错误"}"
                }
            }
        }
    }

    private fun loadTasks() {
        ioExecutor.execute {
            try {
                val tasks = repository.getAll()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && selectedTask == null) renderTasks(tasks)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && selectedTask == null) {
                        statusView.text = "读取任务失败：${error.message ?: "未知错误"}"
                    }
                }
            }
        }
    }

    private fun renderTasks(tasks: List<ResearchTask>) {
        tasksContainer.removeAllViews()
        if (tasks.isEmpty()) {
            tasksContainer.addView(TextView(this).apply {
                text = "还没有调查任务"
                textSize = 15f
                setPadding(0, dp(8), 0, dp(8))
            })
            return
        }
        val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        tasks.forEach { task ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = roundedBackground(0xFFF2F4F7.toInt())
                isClickable = true
                isFocusable = true
                setOnClickListener { showTaskDetail(task) }
            }
            card.addView(TextView(this).apply { text = task.objective; textSize = 16f })
            card.addView(TextView(this).apply {
                text = "${task.status} · ${formatter.format(Date(task.createdAt))}"
                textSize = 12f
                setPadding(0, dp(8), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = "查看任务详情  ›"
                textSize = 13f
                setPadding(0, dp(10), 0, 0)
            })
            tasksContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun showTaskDetail(task: ResearchTask) {
        selectedTask = task
        showingQuestions = false
        showingSourcePlan = false
        val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回任务列表"
            setOnClickListener { showHome() }
        })
        content.addView(TextView(this).apply {
            text = "研究任务详情"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(20))
        })
        addDetailField(content, "研究目标", task.objective)
        addDetailField(content, "创建时间", formatter.format(Date(task.createdAt)))
        addDetailField(content, "当前状态", task.status)
        content.addView(Button(this).apply {
            text = "自动拆解研究问题"
            setOnClickListener { openQuestionDecomposition(task) }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(20) })
        content.addView(TextView(this).apply {
            text = "完全离线的规则分析。生成的问题可以自行编辑、补充或删除。"
            textSize = 13f
            setPadding(0, dp(8), 0, 0)
        })
        content.addView(Button(this).apply {
            text = "制定公开信息采集计划"
            setOnClickListener { openSourcePlan(task) }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun openQuestionDecomposition(task: ResearchTask) {
        showingQuestions = true
        showLoadingScreen(task)
        ioExecutor.execute {
            try {
                var questions = repository.getQuestions(task.id)
                if (questions.isEmpty()) {
                    val generated = ResearchQuestionDecomposer.decompose(task.objective)
                    repository.saveGeneratedQuestions(task.id, generated)
                    questions = repository.getQuestions(task.id)
                }
                val result = questions
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && selectedTask?.id == task.id && showingQuestions) {
                        showQuestionsScreen(task, result)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) showLoadingScreen(task, "拆解失败：${error.message ?: "未知错误"}")
                }
            }
        }
    }

    private fun showLoadingScreen(task: ResearchTask, message: String = "正在分析研究目标…") {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回任务详情"
            setOnClickListener { showTaskDetail(task) }
        })
        content.addView(TextView(this).apply {
            text = message
            textSize = 17f
            setPadding(0, dp(24), 0, 0)
        })
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun showQuestionsScreen(task: ResearchTask, questions: List<ResearchQuestion>) {
        showingQuestions = true
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回任务详情"
            setOnClickListener { showTaskDetail(task) }
        })
        content.addView(TextView(this).apply {
            text = "研究问题拆解"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(8))
        })
        content.addView(TextView(this).apply {
            text = "以下问题由离线规则根据研究目标和识别到的领域生成。它们是调查线索，不代表事实结论。你可以逐条修改。"
            textSize = 14f
            setPadding(0, 0, 0, dp(16))
        })
        if (questions.isEmpty()) {
            content.addView(TextView(this).apply {
                text = "暂未识别出可用问题，请手动添加。"
                textSize = 15f
            })
        }
        questions.forEachIndexed { index, question ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = roundedBackground(0xFFF2F4F7.toInt())
            }
            card.addView(TextView(this).apply {
                text = "${index + 1}. ${question.text}"
                textSize = 15f
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this).apply {
                text = "编辑"
                setOnClickListener { editQuestion(task, question) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(Button(this).apply {
                text = "删除"
                setOnClickListener { confirmDeleteQuestion(task, question) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(actions)
            content.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
        content.addView(Button(this).apply {
            text = "＋ 手动添加问题"
            setOnClickListener { editQuestion(task, null) }
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun editQuestion(task: ResearchTask, question: ResearchQuestion?) {
        val input = EditText(this).apply {
            setText(question?.text.orEmpty())
            minLines = 3
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = "输入需要调查的具体问题"
        }
        AlertDialog.Builder(this)
            .setTitle(if (question == null) "添加研究问题" else "编辑研究问题")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isBlank()) {
                    input.error = "问题不能为空"
                    return@setPositiveButton
                }
                ioExecutor.execute {
                    try {
                        if (question == null) repository.addQuestion(task.id, value)
                        else repository.updateQuestion(question.id, value)
                        val updated = repository.getQuestions(task.id)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed && showingQuestions && selectedTask?.id == task.id) {
                                showQuestionsScreen(task, updated)
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) showLoadingScreen(task, "保存失败：${error.message ?: "未知错误"}")
                        }
                    }
                }
            }
            .show()
    }

    private fun confirmDeleteQuestion(task: ResearchTask, question: ResearchQuestion) {
        AlertDialog.Builder(this)
            .setTitle("删除这个问题？")
            .setMessage(question.text)
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                ioExecutor.execute {
                    repository.deleteQuestion(question.id)
                    val updated = repository.getQuestions(task.id)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && showingQuestions && selectedTask?.id == task.id) {
                            showQuestionsScreen(task, updated)
                        }
                    }
                }
            }
            .show()
    }

    private fun openSourcePlan(task: ResearchTask) {
        showingSourcePlan = true
        showSourcePlanLoading(task)
        ioExecutor.execute {
            try {
                var items = repository.getSourcePlan(task.id)
                if (items.isEmpty()) {
                    val questions = repository.getQuestions(task.id)
                    val generated = ResearchSourcePlanGenerator.generate(task.objective, questions)
                    repository.saveSourcePlan(task.id, generated)
                    items = repository.getSourcePlan(task.id)
                }
                val result = items
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && selectedTask?.id == task.id && showingSourcePlan) {
                        showSourcePlanScreen(task, result)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showSourcePlanLoading(task, "采集计划生成失败：${error.message ?: "未知错误"}")
                    }
                }
            }
        }
    }

    private fun showSourcePlanLoading(task: ResearchTask, message: String = "正在制定公开信息采集计划…") {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回任务详情"
            setOnClickListener { showingSourcePlan = false; showTaskDetail(task) }
        })
        content.addView(TextView(this).apply {
            text = message
            textSize = 17f
            setPadding(0, dp(24), 0, 0)
        })
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun showSourcePlanScreen(task: ResearchTask, items: List<ResearchSourcePlanItem>) {
        showingSourcePlan = true
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        content.addView(Button(this).apply {
            text = "‹ 返回任务详情"
            setOnClickListener { showingSourcePlan = false; showTaskDetail(task) }
        })
        content.addView(TextView(this).apply {
            text = "公开信息采集计划"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(8))
        })
        content.addView(TextView(this).apply {
            text = "根据研究目标和已拆解的问题，离线匹配需要调查的公开信息类型。这里只制定采集方向，不代表已经找到或核实资料。"
            textSize = 14f
            setPadding(0, 0, 0, dp(16))
        })
        if (items.isEmpty()) {
            content.addView(TextView(this).apply {
                text = "当前没有生成可用的采集类型。"
                textSize = 15f
            })
        }
        items.forEachIndexed { index, item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = roundedBackground(0xFFF2F4F7.toInt())
            }
            card.addView(TextView(this).apply {
                text = "${index + 1}. ${item.category}  ·  ${if (item.priority == 1) "优先" else if (item.priority == 2) "常规" else "补充"}"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
            })
            addPlanField(card, "为什么需要", item.purpose)
            addPlanField(card, "建议收集的资料", item.collectionHints)
            if (item.relatedQuestions.isNotEmpty()) {
                addPlanField(card, "对应研究问题", item.relatedQuestions.joinToString("\n") { "• $it" })
            }
            content.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }
        content.addView(Button(this).apply {
            text = "重新生成采集计划"
            setOnClickListener {
                showSourcePlanLoading(task)
                ioExecutor.execute {
                    try {
                        val questions = repository.getQuestions(task.id)
                        val generated = ResearchSourcePlanGenerator.generate(task.objective, questions)
                        repository.saveSourcePlan(task.id, generated)
                        val result = repository.getSourcePlan(task.id)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed && showingSourcePlan && selectedTask?.id == task.id) {
                                showSourcePlanScreen(task, result)
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) showSourcePlanLoading(task, "重新生成失败：${error.message ?: "未知错误"}")
                        }
                    }
                }
            }
        })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(content) })
    }

    private fun addPlanField(container: LinearLayout, label: String, value: String) {
        container.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        })
        container.addView(TextView(this).apply {
            text = value
            textSize = 14f
        })
    }

    private fun addDetailField(container: LinearLayout, label: String, value: String) {
        container.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(6))
        })
        container.addView(TextView(this).apply {
            text = value
            textSize = 17f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = roundedBackground(0xFFF2F4F7.toInt())
        })
    }

    private fun roundedBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @Deprecated("Use the system back dispatcher when migrating to AndroidX Activity")
    override fun onBackPressed() {
        when {
            showingFeeds -> showHome()
            showingSourcePlan && selectedTask != null -> { showingSourcePlan = false; showTaskDetail(selectedTask!!) }
            showingQuestions && selectedTask != null -> showTaskDetail(selectedTask!!)
            selectedTask != null -> showHome()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        ioExecutor.execute { repository.close() }
        ioExecutor.shutdown()
        super.onDestroy()
    }
}
