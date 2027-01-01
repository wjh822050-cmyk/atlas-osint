package com.atlasosint.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AtlasEvidence(
    var title: String = "",
    var source: String = "",
    var url: String = "",
    var published: String = "",
    var location: String = "",
    var fact: String = "",
    var status: String = "待核验",
    var verification: String = ""
)

private data class AtlasTask(
    var question: String,
    var scope: String = "",
    val domains: MutableList<String> = mutableListOf(),
    val evidence: MutableList<AtlasEvidence> = mutableListOf(),
    var assessment: String = "",
    var gaps: String = "",
    var nextIndicators: String = ""
)

class MainActivity : Activity() {
    private val pageNames = listOf("研究任务", "信息搜集", "证据整理", "核验分析", "研究报告")
    private val domainNames = listOf(
        "新闻与媒体", "政府与机构", "卫星与地理空间", "航空与海事",
        "金融与企业", "法律与司法", "网络基础设施", "科研与专利",
        "贸易与供应链", "气象与灾害", "人口与社会统计", "历史档案与多媒体"
    )
    private val tasks = mutableListOf<AtlasTask>()
    private var selectedTask = -1
    private lateinit var body: LinearLayout
    private lateinit var pageTitle: TextView
    private val prefs by lazy { getSharedPreferences("atlas_research", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF172333.toInt()
        window.navigationBarColor = 0xFF172333.toInt()
        loadData()
        buildLayout()
        showPage("研究任务")
    }

    private fun buildLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF2F5F8.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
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
            setPadding(0, dp(3), 0, 0)
        })
        root.addView(header)

        val navScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        pageNames.forEach { name ->
            nav.addView(TextView(this).apply {
                text = name
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(0xFF34465A.toInt())
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { showPage(name) }
            })
        }
        navScroll.addView(nav)
        root.addView(navScroll)

        pageTitle = TextView(this).apply {
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        root.addView(pageTitle)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(24))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun showPage(name: String) {
        pageTitle.text = name
        body.removeAllViews()
        when (name) {
            "研究任务" -> renderTasks()
            "信息搜集" -> renderCollection()
            "证据整理" -> renderEvidence()
            "核验分析" -> renderAnalysis()
            "研究报告" -> renderReport()
        }
    }

    private fun renderTasks() {
        sectionText("从一个明确的问题开始")
        mutedText("输入你要调查、追踪或核实的目标。后续所有环节都会围绕当前任务展开。")
        val question = editField("研究问题 / 调查目标", 3)
        val scope = editField("时间、地点或调查范围（可选）", 2)
        actionButton("创建研究任务") {
            val q = question.text.toString().trim()
            if (q.isNotEmpty()) {
                tasks.add(0, AtlasTask(q, scope.text.toString().trim()))
                selectedTask = 0
                saveData()
                showPage("研究任务")
            } else toast("请先填写研究问题")
        }
        sectionText("已有研究任务")
        if (tasks.isEmpty()) {
            emptyCard("暂无研究任务", "创建一个具体问题，开始一项独立的情报研究。")
        } else {
            tasks.forEachIndexed { index, task ->
                val item = card()
                item.addView(label(if (index == selectedTask) "当前任务" else "研究任务", true))
                item.addView(label(task.question, false))
                if (task.scope.isNotBlank()) item.addView(mutedLabel("范围：" + task.scope))
                item.addView(mutedLabel("数据领域 \${task.domains.size} 项 · 证据 \${task.evidence.size} 条"))
                actionButtonInto(item, if (index == selectedTask) "继续此任务" else "切换到此任务") {
                    selectedTask = index
                    saveData()
                    showPage("信息搜集")
                }
                body.addView(item)
            }
        }
        if (activeTask() != null) {
            sectionText("研究进度")
            progressCard()
            actionButton("继续研究  →") { showPage("信息搜集") }
        }
    }

    private fun renderCollection() {
        if (!requireTask()) return
        taskSummary()
        sectionText("选择与问题相关的数据领域")
        mutedText("只选择对当前问题有帮助的领域。选择结果会进入本任务的搜集范围。")
        val task = activeTask()!!
        domainNames.forEach { domain ->
            val selected = task.domains.contains(domain)
            val item = card()
            item.addView(label(domain, true))
            item.addView(mutedLabel(if (selected) "已加入本任务搜集范围" else "点击加入本任务搜集范围"))
            actionButtonInto(item, if (selected) "移出范围" else "加入范围") {
                if (task.domains.contains(domain)) task.domains.remove(domain) else task.domains.add(domain)
                saveData()
                showPage("信息搜集")
            }
            body.addView(item)
        }
        sectionText("当前阶段说明")
        emptyCard("连接器尚未接入", "这里先完成研究范围配置。真实的 RSS、网站、开放 API、卫星和专业数据库连接器将在后续接入；当前不会伪造自动搜集结果。")
        actionButton("下一步：整理证据  →") { showPage("证据整理") }
    }

    private fun renderEvidence() {
        if (!requireTask()) return
        taskSummary()
        sectionText("添加一条公开来源证据")
        mutedText("可先手动录入材料，验证从搜集到报告的完整流程。自动采集接入后，也会进入同一证据库。")
        val title = editField("材料标题 / 事件名称", 2)
        val source = editField("原始发布者 / 来源名称", 1)
        val url = editField("原始链接（可选）", 1)
        val published = editField("发布时间（尽量填写）", 1)
        val location = editField("地点（可选）", 1)
        val fact = editField("从材料中提取的具体事实", 3)
        actionButton("保存证据") {
            val t = title.text.toString().trim()
            val f = fact.text.toString().trim()
            if (t.isBlank() || f.isBlank()) {
                toast("标题和具体事实不能为空")
            } else {
                activeTask()!!.evidence.add(0, AtlasEvidence(
                    title = t,
                    source = source.text.toString().trim(),
                    url = url.text.toString().trim(),
                    published = published.text.toString().trim(),
                    location = location.text.toString().trim(),
                    fact = f
                ))
                saveData()
                showPage("证据整理")
            }
        }
        sectionText("本任务证据库（\${activeTask()!!.evidence.size}）")
        if (activeTask()!!.evidence.isEmpty()) {
            emptyCard("暂无证据", "添加报道、政府文件、数据记录或其他公开材料。每条证据都保留来源和事实内容。")
        } else {
            activeTask()!!.evidence.forEachIndexed { index, evidence ->
                val item = card()
                item.addView(label(evidence.title, true))
                item.addView(mutedLabel("来源：\${evidence.source.ifBlank { "未填写" }} · 状态：\${evidence.status}"))
                if (evidence.published.isNotBlank()) item.addView(mutedLabel("发布时间：\${evidence.published}"))
                if (evidence.location.isNotBlank()) item.addView(mutedLabel("地点：\${evidence.location}"))
                item.addView(label(evidence.fact, false))
                if (evidence.url.isNotBlank()) item.addView(mutedLabel(evidence.url))
                actionButtonInto(item, "删除这条证据") {
                    activeTask()!!.evidence.removeAt(index)
                    saveData()
                    showPage("证据整理")
                }
                body.addView(item)
            }
        }
        actionButton("下一步：核验分析  →") { showPage("核验分析") }
    }

    private fun renderAnalysis() {
        if (!requireTask()) return
        taskSummary()
        val task = activeTask()!!
        sectionText("逐条核验")
        if (task.evidence.isEmpty()) {
            emptyCard("当前没有证据", "先在“证据整理”中添加材料，再进行核验。")
        } else {
            task.evidence.forEachIndexed { index, evidence ->
                val item = card()
                item.addView(label(evidence.title, true))
                item.addView(mutedLabel("来源：\${evidence.source.ifBlank { "未填写" }}"))
                item.addView(label("当前状态：\${evidence.status}", false))
                actionButtonInto(item, "切换核验状态") {
                    evidence.status = when (evidence.status) {
                        "待核验" -> "已获独立印证"
                        "已获独立印证" -> "存在矛盾"
                        "存在矛盾" -> "无法确认"
                        else -> "待核验"
                    }
                    saveData()
                    showPage("核验分析")
                }
                val note = editFieldInto(item, "核验说明：独立来源、原始文件、矛盾点等", 2, evidence.verification)
                actionButtonInto(item, "保存核验说明") {
                    evidence.verification = note.text.toString().trim()
                    saveData()
                    toast("核验说明已保存")
                }
                body.addView(item)
            }
        }
        sectionText("综合分析")
        val assessment = editField("分析判断：哪些事实已成立？有哪些合理解释？", 4, task.assessment)
        val gaps = editField("信息缺口：哪些关键问题仍未得到回答？", 3, task.gaps)
        val indicators = editField("后续观察：接下来需要关注什么变化或指标？", 3, task.nextIndicators)
        actionButton("保存分析并进入报告") {
            task.assessment = assessment.text.toString().trim()
            task.gaps = gaps.text.toString().trim()
            task.nextIndicators = indicators.text.toString().trim()
            saveData()
            showPage("研究报告")
        }
    }

    private fun renderReport() {
        if (!requireTask()) return
        val task = activeTask()!!
        taskSummary()
        sectionText("研究报告预览")
        val report = buildReport(task)
        val preview = card()
        preview.addView(TextView(this).apply {
            text = report
            textSize = 13f
            setTextColor(0xFF26384B.toInt())
            setTextIsSelectable(true)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        })
        body.addView(preview)
        actionButton("复制 / 分享报告") {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "ATLAS OSINT 研究报告")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(send, "导出研究报告"))
        }
        actionButton("返回核验分析") { showPage("核验分析") }
    }

    private fun buildReport(task: AtlasTask): String {
        val out = StringBuilder()
        out.append("ATLAS OSINT 研究报告\n")
        out.append("生成时间：").append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())).append("\n\n")
        out.append("一、研究问题\n").append(task.question).append("\n")
        if (task.scope.isNotBlank()) out.append("研究范围：").append(task.scope).append("\n")
        out.append("\n二、搜集领域\n")
        out.append(if (task.domains.isEmpty()) "尚未选择数据领域" else task.domains.joinToString("、")).append("\n")
        out.append("\n三、证据与事实\n")
        if (task.evidence.isEmpty()) {
            out.append("暂无录入证据。\n")
        } else {
            task.evidence.forEachIndexed { index, e ->
                out.append(index + 1).append(". ").append(e.title).append("\n")
                out.append("   来源：").append(e.source.ifBlank { "未填写" }).append("\n")
                if (e.published.isNotBlank()) out.append("   发布时间：").append(e.published).append("\n")
                if (e.location.isNotBlank()) out.append("   地点：").append(e.location).append("\n")
                out.append("   事实摘录：").append(e.fact).append("\n")
                out.append("   核验状态：").append(e.status).append("\n")
                if (e.verification.isNotBlank()) out.append("   核验说明：").append(e.verification).append("\n")
                if (e.url.isNotBlank()) out.append("   原始链接：").append(e.url).append("\n")
            }
        }
        out.append("\n四、分析判断\n").append(task.assessment.ifBlank { "尚未填写分析判断。" }).append("\n")
        out.append("\n五、信息缺口\n").append(task.gaps.ifBlank { "尚未填写信息缺口。" }).append("\n")
        out.append("\n六、后续观察重点\n").append(task.nextIndicators.ifBlank { "尚未填写后续观察重点。" }).append("\n")
        out.append("\n说明：本报告仅汇总用户录入的材料与判断；未接入自动采集服务，不代表系统已完成全网检索或独立事实核验。")
        return out.toString()
    }

    private fun progressCard() {
        val task = activeTask() ?: return
        val lines = listOf(
            "研究任务：已建立",
            "搜集范围：\${task.domains.size} 个领域",
            "证据材料：\${task.evidence.size} 条",
            "核验记录：\${task.evidence.count { it.verification.isNotBlank() }} 条",
            "分析判断：\${if (task.assessment.isBlank()) "待填写" else "已填写"}",
            "报告：可随时预览和导出"
        )
        val box = card()
        lines.forEach { box.addView(mutedLabel(it)) }
        body.addView(box)
    }

    private fun taskSummary() {
        val task = activeTask() ?: return
        val box = card()
        box.addView(label("当前研究目标", true))
        box.addView(label(task.question, false))
        if (task.scope.isNotBlank()) box.addView(mutedLabel("范围：\${task.scope}"))
        body.addView(box)
    }

    private fun requireTask(): Boolean {
        if (activeTask() != null) return true
        emptyCard("尚未选择研究任务", "先创建一个研究任务，后续每一步都会与它关联。")
        actionButton("返回研究任务") { showPage("研究任务") }
        return false
    }

    private fun activeTask(): AtlasTask? = if (selectedTask in tasks.indices) tasks[selectedTask] else null

    private fun loadData() {
        try {
            val raw = prefs.getString("tasks_json", "[]") ?: "[]"
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val task = AtlasTask(question = obj.optString("question"), scope = obj.optString("scope"))
                val domainsJson = obj.optJSONArray("domains") ?: JSONArray()
                for (j in 0 until domainsJson.length()) task.domains.add(domainsJson.optString(j))
                val evidenceJson = obj.optJSONArray("evidence") ?: JSONArray()
                for (j in 0 until evidenceJson.length()) {
                    val e = evidenceJson.getJSONObject(j)
                    task.evidence.add(AtlasEvidence(
                        title = e.optString("title"), source = e.optString("source"),
                        url = e.optString("url"), published = e.optString("published"),
                        location = e.optString("location"), fact = e.optString("fact"),
                        status = e.optString("status", "待核验"),
                        verification = e.optString("verification")
                    ))
                }
                task.assessment = obj.optString("assessment")
                task.gaps = obj.optString("gaps")
                task.nextIndicators = obj.optString("nextIndicators")
                tasks.add(task)
            }
            selectedTask = prefs.getInt("selected_task", if (tasks.isNotEmpty()) 0 else -1)
            if (selectedTask !in tasks.indices) selectedTask = if (tasks.isNotEmpty()) 0 else -1
        } catch (_: Exception) {
            tasks.clear()
            selectedTask = -1
        }
    }

    private fun saveData() {
        val array = JSONArray()
        tasks.forEach { task ->
            val obj = JSONObject()
            obj.put("question", task.question)
            obj.put("scope", task.scope)
            obj.put("domains", JSONArray(task.domains))
            val evidenceArray = JSONArray()
            task.evidence.forEach { e ->
                val item = JSONObject()
                item.put("title", e.title)
                item.put("source", e.source)
                item.put("url", e.url)
                item.put("published", e.published)
                item.put("location", e.location)
                item.put("fact", e.fact)
                item.put("status", e.status)
                item.put("verification", e.verification)
                evidenceArray.put(item)
            }
            obj.put("evidence", evidenceArray)
            obj.put("assessment", task.assessment)
            obj.put("gaps", task.gaps)
            obj.put("nextIndicators", task.nextIndicators)
            array.put(obj)
        }
        prefs.edit().putString("tasks_json", array.toString())
            .putInt("selected_task", selectedTask).apply()
    }

    private fun editField(hint: String, lines: Int, value: String = ""): EditText =
        editFieldInto(body, hint, lines, value)

    private fun editFieldInto(parent: LinearLayout, hint: String, lines: Int, value: String = ""): EditText {
        val input = EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 13f
            minLines = lines
            gravity = Gravity.TOP
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setTextColor(0xFF26384B.toInt())
            setHintTextColor(0xFF8A98A8.toInt())
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        parent.addView(input, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
        })
        return input
    }

    private fun sectionText(value: String) {
        body.addView(TextView(this).apply {
            text = value
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF34465A.toInt())
            setPadding(dp(2), dp(10), dp(2), dp(6))
        })
    }

    private fun mutedText(value: String) { body.addView(mutedLabel(value)) }

    private fun label(value: String, bold: Boolean): TextView = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(0xFF26384B.toInt())
        if (bold) setTypeface(null, Typeface.BOLD)
        setPadding(dp(2), dp(3), dp(2), dp(3))
    }

    private fun mutedLabel(value: String): TextView = TextView(this).apply {
        text = value
        textSize = 11f
        setTextColor(0xFF7C8B9B.toInt())
        setPadding(dp(2), dp(3), dp(2), dp(3))
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setBackgroundColor(0xFFFFFFFF.toInt())
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    }

    private fun emptyCard(title: String, detail: String) {
        val item = card()
        item.addView(label(title, true))
        item.addView(mutedLabel(detail))
        body.addView(item)
    }

    private fun actionButton(text: String, action: () -> Unit) {
        actionButtonInto(body, text, action)
    }

    private fun actionButtonInto(parent: LinearLayout, text: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 12f
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        })
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}