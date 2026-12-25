package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

data class TopicSource(val name: String, val url: String, val category: String)

class MainActivity : Activity() {
    private val sources = listOf(
        TopicSource("台湾国防部", "https://www.mnd.gov.tw/", "两岸官方"),
        TopicSource("台湾海巡署", "https://www.cga.gov.tw/", "两岸官方"),
        TopicSource("中国国防部", "https://www.mod.gov.cn/", "两岸官方"),
        TopicSource("国务院台湾事务办公室", "https://www.gwytb.gov.cn/", "两岸官方"),
        TopicSource("中国海警局", "https://www.ccg.gov.cn/", "两岸官方"),
        TopicSource("日本防卫省", "https://www.mod.go.jp/", "国际官方"),
        TopicSource("美国国防部", "https://www.defense.gov/", "国际官方"),
        TopicSource("Reuters 路透社", "https://www.reuters.com/", "国际媒体"),
        TopicSource("美联社 AP", "https://apnews.com/", "国际媒体"),
        TopicSource("中央社 CNA", "https://www.cna.com.tw/", "国际媒体"),
        TopicSource("CSIS ChinaPower", "https://chinapower.csis.org/", "研究机构"),
        TopicSource("Taiwan Security Monitor", "https://tsm.schar.gmu.edu/", "动态数据库")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun baseLayout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(28, 24, 28, 24)
        setBackgroundColor(0xFFF7F8FA.toInt())
    }

    private fun text(value: String, size: Float = 15f, color: Int = 0xFF253047.toInt()): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(0, 8, 0, 8)
        }

    private fun showHome() {
        val root = baseLayout().apply { gravity = Gravity.CENTER }
        root.addView(text("ATLAS OSINT", 26f))
        root.addView(text("基础框架已就绪", 16f, 0xFF596579.toInt()))
        root.addView(text("功能模块尚未接入", 13f, 0xFF8792A2.toInt()))
        root.addView(text("台海局势", 16f, 0xFF245A9A.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            setOnClickListener { showMessages() }
            isClickable = true
            isFocusable = true
        })
        setContentView(root)
    }

    private fun showMessages() {
        val root = baseLayout()
        root.addView(text("‹ 返回首页", 15f, 0xFF245A9A.toInt()).apply {
            setOnClickListener { showHome() }
            isClickable = true
        })
        root.addView(text("台海局势 · 消息列表", 22f))
        root.addView(text("消息列表", 16f))
        root.addView(text("目前尚无已采集消息。", 14f, 0xFF687386.toInt()))
        root.addView(text("已内置来源（" + sources.size + "）", 17f))
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sources.forEach { source ->
            list.addView(text(source.name + " · " + source.category, 14f))
        }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }
}
