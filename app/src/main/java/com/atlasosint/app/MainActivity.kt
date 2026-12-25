package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private data class ProcessStage(
    val title: String,
    val english: String,
    val purpose: String,
    val actions: List<String>,
    val input: String,
    val output: String,
    val gate: String
)

class MainActivity : Activity() {

    private val ink = Color.rgb(27, 39, 57)
    private val muted = Color.rgb(102, 115, 134)
    private val accent = Color.rgb(39, 91, 145)
    private val pageColor = Color.rgb(245, 247, 250)

    private val stages = listOf(
        ProcessStage(
            "情报需求接收", "DIRECTION & REQUIREMENTS",
            "把用户要解决的问题转成明确、可管理的情报任务。",
            listOf(
                "记录任务背景、决策需求和希望解决的问题。",
                "明确目标对象、地理范围、时间范围及观察期限。",
                "设置优先级、交付对象、更新频率和产品形式。",
                "形成核心情报问题（PIR / Key Intelligence Questions）。"
            ),
            "用户问题、背景材料、目标范围、时间边界、决策用途。",
            "结构化任务卡、核心情报问题、任务优先级和交付要求。",
            "问题必须明确到可以判断需要什么信息才能回答，不能只写宽泛主题。"
        ),
        ProcessStage(
            "需求分析与拆解", "REQUIREMENTS ANALYSIS",
            "把核心问题拆成可搜集、可验证、可持续跟踪的子问题。",
            listOf(
                "将核心情报问题拆分为具体子问题和信息需求。",
                "为每项需求定义可观察指标、相关事件和时间窗口。",
                "列出待验证假设、替代解释及已知信息缺口。",
                "标注每项需求的重要性、时效性和证据要求。"
            ),
            "核心情报问题、现有证据、已知事实、用户约束。",
            "子问题清单、搜集需求（Collection Requirements）、指标与信息缺口。",
            "每项搜集需求都必须对应一个具体问题或指标，避免无目标采集。"
        ),
        ProcessStage(
            "搜集计划与来源配置", "COLLECTION PLANNING",
            "为每项搜集需求匹配合适的公开信息门类、来源和获取路径。",
            listOf(
                "按需求匹配官方、媒体、研究、地理空间、海空交通等来源类型。",
                "优先原始发布者和结构化公开数据，并安排独立来源交叉验证。",
                "按可用性选择获取路径：官方 API / 开放数据 → RSS / Atom → 官方网页或公开文件。",
                "定义语言、更新频率、时间范围、失败重试和替代来源。",
                "记录来源相关性、访问方式、使用限制和验证状态。"
            ),
            "搜集需求、指标、时间范围、合法访问条件和来源目录。",
            "搜集矩阵、来源清单、接口优先级、更新计划及备用路径。",
            "来源必须能解释其与情报需求的关系；不能仅因可访问就纳入任务。"
        ),
        ProcessStage(
            "公开信息采集", "COLLECTION",
            "按照搜集计划获取合法公开信息，并留下可审计的采集记录。",
            listOf(
                "按连接器和来源建立任务队列，支持并行、限速和故障隔离。",
                "逐项记录请求、响应、实际提取条数、耗时和失败原因。",
                "对超时、限流、格式变化设置有限重试及降级路径。",
                "保存原始链接、发布时间、采集时间、来源标识和原始内容。",
                "只有真正提取到符合需求的信息才计为内容采集成功。"
            ),
            "已批准的搜集计划、来源连接器、时间范围和采集策略。",
            "原始公开资料、来源日志、采集进度、失败清单和覆盖情况。",
            "HTTP 200 或网页可打开不等于采集成功；必须验证实际内容和需求相关性。"
        ),
        ProcessStage(
            "处理与利用", "PROCESSING & EXPLOITATION",
            "把不同格式、语言和来源的信息整理成统一、可追溯的证据记录。",
            listOf(
                "解析网页、RSS / Atom、JSON、CSV、PDF及其他获准公开格式。",
                "保留原文并提供翻译，统一时区、日期、语言和字段格式。",
                "进行精确去重与近似重复识别，保留转载关系。",
                "识别人名、机构、地点、装备、事件及其时间关联。",
                "保留原始材料、引用片段、来源链接和处理过程。"
            ),
            "原始资料、采集日志、内容元数据和解析规则。",
            "标准化证据记录、事件候选、实体索引、重复关系和处理异常。",
            "任何整理结果都必须能回溯原始材料；翻译和摘要不得覆盖原文。"
        ),
        ProcessStage(
            "分析与研判", "ANALYSIS & PRODUCTION",
            "围绕情报问题组织证据，形成有依据且明确区分事实与判断的分析。",
            listOf(
                "建立事件时间线、参与方关系、地理关联和变化趋势。",
                "对重要事实进行多来源交叉验证，识别来源依赖和矛盾信息。",
                "比较竞争性假设，记录支持证据、反证和替代解释。",
                "区分已证实事实、来源陈述、分析判断和未知事项。",
                "说明判断依据、置信程度、关键假设和信息缺口。"
            ),
            "标准化证据、核心问题、事件关联、指标变化和分析假设。",
            "分析记录、事件时间线、证据矩阵、判断及待解决的信息缺口。",
            "结论必须有证据链；不能把单一来源陈述或推测写成已证实事实。"
        ),
        ProcessStage(
            "情报产品与分发", "DISSEMINATION",
            "将分析结果转换为适合不同使用场景的可追溯产品。",
            listOf(
                "生成执行摘要、专题报告、事件时间线和定期简报。",
                "按用户需求组织事实、分析判断、影响、风险和未知事项。",
                "为关键结论附原始来源、引用位置和证据关联。",
                "注明时间截点、范围限制、置信程度和信息缺口。",
                "按任务需要导出、归档或向指定使用者分发。"
            ),
            "分析记录、证据矩阵、任务交付要求和报告模板。",
            "带引用的简报、专题报告、事件报告、预警记录和归档版本。",
            "读者必须能够区分事实与判断，并能从结论追溯到公开来源。"
        ),
        ProcessStage(
            "持续监测与反馈", "MONITORING & FEEDBACK",
            "根据已定义指标持续发现变化，并将新信息反馈到下一轮任务。",
            listOf(
                "为重点指标、对象和事件建立监测清单及变化阈值。",
                "按时效和来源能力安排刷新周期与增量采集。",
                "发现新事件、指标变化、来源中断或证据冲突时生成提示。",
                "定期复核搜集覆盖、来源质量和未解决的信息缺口。",
                "根据新情况调整问题、优先级、来源计划和报告。"
            ),
            "持续监测指标、既有证据、事件基线、刷新计划和预警规则。",
            "变化记录、监测简报、预警提示、更新后的需求和搜集计划。",
            "每次变化都要保留前后证据与时间；监测结果必须能反馈到具体情报问题。"
        )
    )

    private val sourceDisciplines = listOf(
        "政府与外交" to "政府公告、外交声明、议会记录、法律法规和官方数据。",
        "国防与安全" to "国防部门、军方公开发布、海警、演训通报和安全政策文件。",
        "新闻与媒体" to "国际通讯社、区域媒体、地方媒体及多语言报道。",
        "海事与港口" to "公开船舶数据、港口公告、航线动态和海事安全信息。",
        "航空与交通" to "公开航班数据、机场公告、航行通告和运输运行信息。",
        "地理空间与环境" to "合法公开的卫星影像、地图、天气、海况和灾害数据。",
        "经济与基础设施" to "贸易、能源、供应链、港口、电信和关键基础设施公开资料。",
        "研究与学术" to "智库报告、大学研究、论文、调查和专业数据库。",
        "公共社交信息" to "公开社交媒体、公开论坛、公开声明和可访问的现场资料。",
        "公共记录与企业" to "法院公告、企业登记、采购招标、统计和监管文件。",
        "人道与应急" to "灾害通报、救援信息、民防公告和人道组织公开资料。"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        // Remove the previous news timeline cache. This shell does not load or retain collected stories.
        getSharedPreferences("taiwan_timeline", MODE_PRIVATE).edit().clear().apply()
        home()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun page(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(28))
        setBackgroundColor(pageColor)
    }

    private fun show(content: LinearLayout) {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            addView(content, ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(scroll)
    }

    private fun label(
        parent: LinearLayout,
        value: String,
        size: Float = 14f,
        color: Int = ink,
        bold: Boolean = false,
        bottom: Int = 8
    ): TextView {
        val view = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(bottom))
            gravity = Gravity.START
        }
        parent.addView(view)
        return view
    }

    private fun panel(parent: LinearLayout, color: Int = Color.WHITE): LinearLayout {
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(8))
            background = rounded(color)
        }
        parent.addView(view, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        return view
    }

    private fun action(
        parent: LinearLayout,
        title: String,
        primary: Boolean = true,
        onClick: () -> Unit
    ) {
        val view = TextView(this).apply {
            text = title
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else accent)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(if (primary) accent else Color.rgb(231, 238, 246), 12)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        parent.addView(view, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })
    }

    private fun section(parent: LinearLayout, title: String, body: String) {
        val box = panel(parent)
        label(box, title, 15f, ink, true, 6)
        label(box, body, 13f, muted, false, 2)
    }

    private fun bulletList(parent: LinearLayout, items: List<String>) {
        items.forEach { item ->
            label(parent, "•  $item", 13f, ink, false, 9)
        }
    }

    private fun header(parent: LinearLayout, eyebrow: String, title: String, description: String) {
        val box = panel(parent, ink)
        label(box, eyebrow, 10f, Color.rgb(174, 197, 221), true, 9)
        label(box, title, 25f, Color.WHITE, true, 8)
        label(box, description, 13f, Color.rgb(220, 228, 238), false, 8)
    }

    private fun home() {
        val root = page()
        header(
            root,
            "PUBLIC-SOURCE INTELLIGENCE WORKBENCH",
            "ATLAS OSINT",
            "参照情报需求、搜集、处理、分析、分发与反馈循环定制的公开信息工作流程。"
        )

        val status = panel(root, Color.rgb(255, 248, 232))
        label(status, "空壳模式 · 流程已配置", 15f, Color.rgb(128, 83, 24), true, 6)
        label(
            status,
            "当前版本只保留流程、页面和导航。没有内置来源、网络采集、旧消息、自动评级或后台任务。",
            12f, Color.rgb(116, 94, 65), false, 2
        )

        val stats = panel(root)
        label(stats, "系统骨架", 15f, ink, true, 10)
        label(stats, "08 个工作阶段     11 类搜集门类     0 个已接入连接器", 13f, accent, true, 4)
        label(stats, "阶段功能状态：尚未接入；不显示虚假的采集进度或分析结果。", 12f, muted, false, 4)

        label(root, "IC 式情报工作流程", 18f, ink, true, 10)
        label(root, "按顺序推进，也可以直接打开任一阶段查看标准流程。", 12f, muted, false, 10)

        stages.forEachIndexed { index, stage ->
            val tile = panel(root)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            tile.addView(row)
            val number = TextView(this).apply {
                text = String.format("%02d", index + 1)
                textSize = 17f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = rounded(accent, 10)
            }
            row.addView(number, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                rightMargin = dp(12)
            })
            val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            row.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            label(titles, stage.title, 15f, ink, true, 3)
            label(titles, stage.english, 9f, muted, true, 0)
            label(tile, "流程已定义  ·  功能未接入", 11f, muted, false, 0)
            tile.isClickable = true
            tile.isFocusable = true
            tile.setOnClickListener { stagePage(index) }
        }

        label(root, "公开信息搜集门类", 18f, ink, true, 10)
        label(root, "以下是规划分类，不代表已接入具体网站、账号、API 或数据服务。", 12f, muted, false, 10)
        sourceDisciplines.forEach { (title, description) ->
            section(root, title, description)
        }

        label(root, "系统设计原则", 18f, ink, true, 10)
        section(root, "需求驱动", "每个来源和每次采集都必须对应具体情报问题或监测指标。")
        section(root, "证据可追溯", "保留原始公开来源、时间、引用和处理记录，结论可以回溯。")
        section(root, "事实与判断分离", "明确区分原始事实、来源说法、分析判断、假设和未知事项。")
        section(root, "合法公开信息", "只规划合法可访问的公开信息，不绕过认证、访问控制或技术限制。")

        action(root, "从第 1 阶段开始：情报需求接收") { stagePage(0) }
        show(root)
    }

    private fun stagePage(index: Int) {
        val stage = stages[index]
        val root = page()

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(top, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        val back = TextView(this).apply {
            text = "‹ 流程总览"
            textSize = 14f
            setTextColor(accent)
            isClickable = true
            isFocusable = true
            setOnClickListener { home() }
        }
        top.addView(back)
        val spacer = View(this)
        top.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        label(top, "${index + 1} / ${stages.size}", 12f, muted, true, 0)

        header(root, stage.english, stage.title, stage.purpose)

        val status = panel(root, Color.rgb(255, 248, 232))
        label(status, "未接入 · 流程定义已完成", 14f, Color.rgb(128, 83, 24), true, 4)
        label(status, "本页面说明该阶段应该如何工作；当前不会执行搜集、分析、保存或分发。", 12f, Color.rgb(116, 94, 65), false, 2)

        val work = panel(root)
        label(work, "执行步骤", 16f, ink, true, 4)
        bulletList(work, stage.actions)

        section(root, "输入", stage.input)
        section(root, "预期产出", stage.output)
        section(root, "验收门槛", stage.gate)

        if (index == 2) {
            val sources = panel(root)
            label(sources, "来源匹配参考", 16f, ink, true, 4)
            bulletList(sources, sourceDisciplines.map { "${it.first}：${it.second}" })
            label(
                sources,
                "获取路径按来源实际能力选择：官方 API / 开放数据 → RSS / Atom → 官方网页或公开文件。不存在统一适用的单一接口。",
                12f, muted, false, 3
            )
        }

        if (index == 3) {
            section(
                root,
                "采集成功定义",
                "必须拿到真实内容、识别出内容记录，并确认与搜集需求相关。仅 HTTP 200、页面可打开或连接成功都不算完成。"
            )
        }

        if (index == 5) {
            section(
                root,
                "分析纪律",
                "不对单篇文章做自动化等级评分。分析判断须说明证据、反证、替代解释、置信程度和限制条件。"
            )
        }

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(nav, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        if (index > 0) {
            val previous = TextView(this).apply {
                text = "上一阶段"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(accent)
                setPadding(dp(10), dp(13), dp(10), dp(13))
                background = rounded(Color.rgb(231, 238, 246), 10)
                isClickable = true
                isFocusable = true
                setOnClickListener { stagePage(index - 1) }
            }
            nav.addView(previous, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            })
        }
        val next = TextView(this).apply {
            text = if (index == stages.lastIndex) "返回流程总览" else "下一阶段"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(13), dp(10), dp(13))
            background = rounded(accent, 10)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (index == stages.lastIndex) home() else stagePage(index + 1)
            }
        }
        nav.addView(next, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
        })

        show(root)
    }
}
