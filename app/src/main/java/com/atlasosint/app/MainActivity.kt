package com.atlasosint.app

import android.app.Activity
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
import com.atlasosint.app.data.ResearchTask
import com.atlasosint.app.data.ResearchTaskRepository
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ResearchTaskRepository(applicationContext)
        showHome()
    }

    private fun showHome() {
        selectedTask = null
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
        content.addView(
            objectiveInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        createButton = Button(this).apply {
            text = "创建调查任务"
            setOnClickListener { createTask() }
        }
        content.addView(
            createButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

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
            card.addView(TextView(this).apply {
                text = task.objective
                textSize = 16f
            })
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
            tasksContainer.addView(
                card,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            )
        }
    }

    private fun showTaskDetail(task: ResearchTask) {
        selectedTask = task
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

        content.addView(TextView(this).apply {
            text = "该页面展示已保存的任务信息。后续研究步骤将在此任务下继续进行。"
            textSize = 14f
            setPadding(0, dp(18), 0, 0)
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(content)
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
        if (selectedTask != null) {
            showHome()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        ioExecutor.execute { repository.close() }
        ioExecutor.shutdown()
        super.onDestroy()
    }
}
