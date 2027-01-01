package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.content.Context

/**
 * ATLAS OSINT research-workbench prototype.
 * This first connected UI demonstrates the complete task-driven workflow.
 * It intentionally does not fabricate evidence or claim that connectors run.
 */
class MainActivity : Activity() {
    private val pages = listOf("研究任务", "信息搜集", "证据整理", "核验分析", "研究报告", "数据领域")
    private val tasks = mutableListOf<String>()
    private var selectedTask = -1
    private lateinit var content: LinearLayout
    private lateinit var pageLabel: TextView
    private lateinit var taskInput: EditText
    private var currentPage = "研究任务"

    private val domains = listOf(
        "新闻与媒体" to "新闻报道、通讯社、专业媒体",
        "政府与机构" to "政府公告、政策文件、国际组织",
        "卫星与地理空间" to "卫星影像、地图、地理数据",
        "航空与海事" to "航班、船舶、港口与运输动态",
        "金融与企业" to "公司资料、市场数据、工商信息",
        "法律与司法" to "法律法规、判决、法院与案件资料",
        "网络基础设施" to "域名、IP、网络公开测量数据",
        "科研与专利" to "论文、研究机构、专利数据库",
        "贸易与供应链" to "贸易统计、海关与供应链资料",
        "气象与灾害" to "天气、地震、灾害与环境数据",
        "人口与社会统计" to "人口普查、社会与经济统计",
        "历史档案与多媒体" to "历史档案、图片、视频与公开记录"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF172333.toInt()
        window.navigationBarColor = 0xFF172333.toInt()
        val saved = getSharedPreferences("atlas_workbench", Context.MODE_PRIVATE)
            .getString("tasks", "") ?: ""
        if (saved.isNotBlank()) tasks.addAll(saved.split("\n").filter { it.isNotBlank() })
        selectedTask = getSharedPreferences("atlas_workbench", Context.MODE_PRIVATE)
            .getInt("selected", if (tasks.isNotEmpty()) 0 else -1)
        if (selectedTask !in tasks.indices) selectedTask = if (tasks.isNotEmpty()) 0 else -1
        buildShell()
        showPage("研究任务")
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF3F6F9.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(10))
            setBackgroundColor(0xFF172333.toInt())
        }
        header.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        header.addView(TextView(this).apply {
            text = "面向个人的全领域公开信息情报研究系统"
            textSize = 11f
            setTextColor(0xFFB8C6D5.toInt())
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(header)

        val navScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        pages.forEach { page ->
            val tab = TextView(this).apply {
                text = page
                textSize = 13f
                setTextColor(0xFF34465A.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(11), dp(13), dp(11))
                setOnClickListener { showPage(page) }
            }
            nav.addView(tab)
        }
        navScroll.addView(nav)
        root.addView(navScroll)

        pageLabel = TextView(this).apply {
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
            setPadding(dp(18), dp(13), dp(18), dp(8))
        }
        root.addView(pageLabel)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(22))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun showPage(page: String) {
        currentPage = page
        pageLabel.text = page
        content.removeAllViews()
        when (page) {
            "研究任务" -> renderTasks()
            "信息搜集" -> renderCollection()
            "证据整理" -> renderEvidence()
            "核验分析" -> renderAnalysis()
            "研究报告" -> renderReport()
            "数据领域" -> renderDomains()
        }
    }

    private fun renderTasks() {
        addText("从一个明确的问题开始", 15f, 0xFF34465A.toInt(), true)
        addText("输入你要调查、追踪或核实的目标。后续环节都会围绕当前选中的任务展开。", 12f, 0xFF718096.toInt())
        taskInput = EditText(this).apply {
            hint = "例如：最近十天中国在台湾海峡周边的军事活动"
            textSize = 14f
            minLines = 2
            gravity = Gravity.TOP
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        content.addView(taskInput, matchWrap().apply { topMargin = dp(12) })
        addButton("创建研究任务") {
            val value = taskInput.text.toString().trim()
            if (value.isNotEmpty()) {
                tasks.add(0, value)
                selectedTask = 0
                saveTasks()
                showPage("研究任务")
            }
        }
        addSection("已有研究任务")
        if (tasks.isEmpty()) {
            emptyCard("还没有研究任务", "创建一个具体问题，ATLAS 将以它作为后续研究流程的中心。")
        } else {
            tasks.forEachIndexed { index, task ->
                val selected = index == selectedTask
                val card = card()
                card.addView(TextView(this).apply {
                    text = if (selected) "当前任务  ·  $task" else task
                    textSize = 14f
                    setTextColor(if (selected) 0xFF175A87.toInt() else 0xFF26384B.toInt())
                    setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                })
                card.addView(TextView(this).apply {
                    text = "点击选择此任务，进入搜集、证据、核验和报告环节"
                    textSize = 11f
                    setTextColor(0xFF8290A0.toInt())
                    setPadding(0, dp(6), 0, 0)
                })
                card.setOnClickListener {
                    selectedTask = index
                    saveTasks()
                    showPage("研究任务")
                }
                content.addView(card)
            }
        }
        if (selectedTask >= 0) {
            addSection("研究流程")
            addText("当前目标：${tasks[selectedTask]}", 13f, 0xFF34465A.toInt(), true)
            addButton("进入信息搜集  →") { showPage("信息搜集") }
        }
    }

    private fun renderCollection() {
        taskIntro()
        addText("按研究问题选择需要调用的数据领域。数据领域目前是界面原型，尚未连接真实外部数据源。", 12f, 0xFF718096.toInt())
        addSection("搜集范围")
        domains.forEach { (name, description) ->
            val item = card()
            item.addView(TextView(this).apply {
                text = name
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF26384B.toInt())
            })
            item.addView(TextView(this).apply {
                text = description + "   ·   尚未接入"
                textSize = 11f
                setTextColor(0xFF8290A0.toInt())
                setPadding(0, dp(4), 0, 0)
            })
            content.addView(item)
        }
        addButton("下一步：证据整理  →") { showPage("证据整理") }
    }

    private fun renderEvidence() {
        taskIntro()
        addText("这里集中呈现搜集到的原始材料，并提取可核查的事实。每条证据未来应保留原始链接、发布时间、采集时间和出处。", 12f, 0xFF718096.toInt())
        addSection("证据列表")
        emptyCard("暂无证据", "当前没有连接数据源，也没有执行采集。不会用演示数据冒充真实证据。")
        addButton("下一步：核验分析  →") { showPage("核验分析") }
    }

    private fun renderAnalysis() {
        taskIntro()
        addText("对证据进行交叉核对，识别来源独立性、相互矛盾之处和仍未解决的信息缺口。", 12f, 0xFF718096.toInt())
        addSection("核验状态")
        emptyCard("等待证据输入", "有证据后，在这里查看来源是否独立、事实是否相互印证，以及哪些说法仍缺乏支持。")
        addSection("分析判断")
        emptyCard("尚无分析结论", "结论必须能够追溯到证据，并区分已证实事实、合理判断和未知事项。")
        addButton("下一步：研究报告  →") { showPage("研究报告") }
    }

    private fun renderReport() {
        taskIntro()
        addText("把研究过程整理为可阅读、可追溯的成果。", 12f, 0xFF718096.toInt())
        addSection("报告结构")
        listOf(
            "研究问题与范围",
            "关键事实与时间线",
            "地点与相关对象",
            "证据来源及交叉核验",
            "分析判断与可信程度",
            "信息缺口及后续观察重点"
        ).forEach { addBullet(it) }
        emptyCard("报告尚未生成", "需要先有真实证据和分析结果。当前原型只展示报告结构，不生成虚构结论。")
        addButton("返回研究任务") { showPage("研究任务") }
    }

    private fun renderDomains() {
        addText("全领域公开信息覆盖能力", 15f, 0xFF34465A.toInt(), true)
        addText("这些是可按研究问题调用的数据领域，不代表所有数据都会自动进入首页。", 12f, 0xFF718096.toInt())
        domains.forEachIndexed { index, pair ->
            val item = card()
            item.addView(TextView(this).apply {
                text = "${index + 1}. ${pair.first}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF26384B.toInt())
            })
            item.addView(TextView(this).apply {
                text = pair.second
                textSize = 11f
                setTextColor(0xFF8290A0.toInt())
                setPadding(0, dp(4), 0, 0)
            })
            content.addView(item)
        }
        addText("接入状态：当前为架构展示阶段，尚无真实连接器。", 12f, 0xFF9A6B2F.toInt())
    }

    private fun taskIntro() {
        if (selectedTask < 0 || selectedTask !in tasks.indices) {
            emptyCard("尚未选择研究任务", "先到“研究任务”创建或选择一个具体问题。")
        } else {
            val box = card()
            box.addView(TextView(this).apply {
                text = "当前研究目标"
                textSize = 11f
                setTextColor(0xFF8290A0.toInt())
            })
            box.addView(TextView(this).apply {
                text = tasks[selectedTask]
                textSize = 14f
                setTextColor(0xFF26384B.toInt())
                setPadding(0, dp(4), 0, 0)
            })
            content.addView(box)
        }
    }

    private fun saveTasks() {
        getSharedPreferences("atlas_workbench", Context.MODE_PRIVATE).edit()
            .putString("tasks", tasks.joinToString("\n"))
            .putInt("selected", selectedTask)
            .apply()
    }

    private fun addSection(value: String) {
        val label = TextView(this).apply {
            text = value
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF34465A.toInt())
            setPadding(dp(2), dp(16), dp(2), dp(6))
        }
        content.addView(label)
    }

    private fun addText(value: String, size: Float, color: Int, bold: Boolean = false) {
        content.addView(TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(dp(2), dp(5), dp(2), dp(5))
        })
    }

    private fun addBullet(value: String) {
        addText("•  $value", 13f, 0xFF46566A.toInt())
    }

    private fun emptyCard(title: String, detail: String) {
        val box = card()
        box.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF46566A.toInt())
        })
        box.addView(TextView(this).apply {
            text = detail
            textSize = 12f
            setTextColor(0xFF8290A0.toInt())
            setPadding(0, dp(5), 0, 0)
        })
        content.addView(box)
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(12), dp(13), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
            val params = matchWrap()
            params.bottomMargin = dp(8)
            layoutParams = params
        }
    }

    private fun addButton(label: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            setOnClickListener { action() }
        }
        content.addView(button, matchWrap().apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
