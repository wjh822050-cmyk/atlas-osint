package com.atlasosint.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private data class ResearchEvidence(
    val title:String, val source:String, val url:String, val date:String, val summary:String,
    var status:String="待核验", var note:String=""
)
private data class ResearchTask(
    var question:String, var scope:String, val evidence:MutableList<ResearchEvidence> = mutableListOf(),
    var assessment:String="", var gaps:String="", var indicators:String="",
    var completedStep:Int=-1, var collected:Boolean=false, var verificationReviewed:Boolean=false
)

class ResearchActivity: Activity() {
    private val prefs by lazy { getSharedPreferences("atlas_connected_research", Context.MODE_PRIVATE) }
    private val tasks= mutableListOf<ResearchTask>()
    private var selected=0
    private var page=0
    private val handler=Handler(Looper.getMainLooper())
    private val pool=Executors.newFixedThreadPool(12)
    private lateinit var root:LinearLayout
    private lateinit var body:LinearLayout
    private lateinit var status:TextView
    private val navButtons= mutableListOf<Button>()
    private var running=false

    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); load(); build(); render() }
    private fun build() {
        window.statusBarColor=0xFF172333.toInt(); window.navigationBarColor=0xFF172333.toInt()
        root=LinearLayout(this).apply { orientation=1; setBackgroundColor(0xFFF2F5F8.toInt()) }
        val head=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(12),dp(16),dp(8)); setBackgroundColor(0xFF172333.toInt()) }
        head.addView(txt("ATLAS OSINT · 研究工作台",20,true,0xFFFFFFFF.toInt()))
        head.addView(txt("研究目标 → 来源搜集 → 证据核验 → 分析评估 → 报告 → 后续跟踪",11,false,0xFFB8C6D5.toInt()))
        root.addView(head)
        val nav=LinearLayout(this).apply { orientation=0; setBackgroundColor(-1) }
        listOf("研究目标","来源搜集","证据核验","分析评估","研究报告","后续跟踪").forEachIndexed { i,n -> val b=Button(this).apply { text=n; isAllCaps=false; textSize=11f; setOnClickListener { page=i; render() } }; navButtons.add(b); nav.addView(b,LinearLayout.LayoutParams(dp(112),-2)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false; addView(nav) })
        status=txt("本地研究库 · 来源来自项目已配置的 RSS/API 清单",11,false,0xFF607184.toInt()); status.setPadding(dp(12),dp(6),dp(12),dp(6)); root.addView(status)
        val sc=ScrollView(this); body=LinearLayout(this).apply { orientation=1; setPadding(dp(14),dp(6),dp(14),dp(24)) }; sc.addView(body); root.addView(sc,LinearLayout.LayoutParams(-1,0,1f)); setContentView(root)
    }
    private fun render() { val t=active(); navButtons.forEachIndexed { i,b -> val done=i <= (t?.completedStep ?: -1); b.text=(if(done) "✓ " else "")+listOf("研究目标","来源搜集","证据核验","分析评估","研究报告","后续跟踪")[i]; b.isEnabled=i <= ((t?.completedStep ?: -1)+1) }; body.removeAllViews(); when(page){0->targetPage();1->collectPage();2->verifyPage();3->analysisPage();4->reportPage();else->followUpPage()} }
    private fun active()=if(selected in tasks.indices) tasks[selected] else null
    private fun targetPage() {
        heading("建立研究任务")
        val q=field("研究问题，例如：中国近期在台湾海峡周边的军事活动",3,active()?.question.orEmpty())
        val scope=field("时间 / 地点 / 研究范围（可选）",2,active()?.scope.orEmpty())
        button(if(active()==null) "创建研究任务并进入下一步 →" else "保存目标并重新开始后续步骤 →") {
            if(q.text.toString().isBlank()){ toast("先填写研究问题"); return@button }
            val question=q.text.toString().trim(); val range=scope.text.toString().trim()
            if(active()==null){ tasks.add(ResearchTask(question,range)); selected=tasks.lastIndex }
            else { val t=active()!!; if(t.question!=question || t.scope!=range){ t.evidence.clear(); t.assessment=""; t.gaps=""; t.indicators=""; t.collected=false; t.verificationReviewed=false; toast("研究目标已改变，旧证据已清空，后续步骤需要重新完成") }; t.question=question; t.scope=range }
            active()!!.completedStep=0; save(); page=1; render()
        }
        heading("当前任务与流程状态")
        tasks.forEachIndexed { i,t ->
            card("任务：${t.question}","范围：${t.scope.ifBlank{"未限定"}}\n来源证据：${t.evidence.size} 条\n核验记录：${t.evidence.count{it.status!="待核验"}} 条") {
                selected=i; save(); page=1; render()
            }
        }
        if(active()!=null) button("继续当前研究 →"){page=1;render()}
    }
    private fun collectPage() {
        val t=active() ?: run { empty("请先建立研究目标"); return }
        heading("来源搜集 · 当前研究任务"); info(t.question)
        info("已配置来源：${NEWS_FEEDS.size} 个 RSS / Atom / API 入口。搜集时按研究目标匹配来源名称和报道内容；不相关来源不会作为证据。")
        info("来源选择规则：按研究目标匹配来源；扩大范围只增加来源数量，不取消报道内容与研究问题的相关性筛选。")
        button(if(running) "正在搜集…" else "按研究目标搜集相关来源") { collect(false) }
        button("扩大来源范围（仍按研究问题筛选）") { collect(true) }
        info("本次任务证据：${t.evidence.size} 条 · 涉及来源：${t.evidence.map{it.source}.distinct().size} 个")
        t.evidence.sortedByDescending{it.date}.take(15).forEach { card(it.title,"${it.source} · ${it.date}\n${it.summary.take(220)}") { open(it.url) } }
        button(if(t.collected) "完成搜集，进入证据核验 →" else "先完成一次成功的来源搜集") { if(!t.collected){toast("请先完成来源搜集，至少一个来源成功");return@button}; t.completedStep=maxOf(t.completedStep,1); t.verificationReviewed=false; save(); page=2; render() }
    }
    private fun collect(all:Boolean) {
        val t=active() ?: return
        if(running) return
        running=true
        t.collected=false; t.verificationReviewed=false; t.completedStep=minOf(t.completedStep,0)
        t.assessment=""; t.gaps=""; t.indicators=""
        t.evidence.forEach { it.status="待核验"; it.note="" }
        val terms=extractTerms(t.question+" "+t.scope)
        val feeds=if(all) NEWS_FEEDS else NEWS_FEEDS.filter { f ->
            val n=f.name.lowercase(Locale.ROOT)
            relevantFeed(n,t.question) || terms.any { term -> term.length>=3 && n.contains(term.lowercase(Locale.ROOT)) }
        }
        if(feeds.isEmpty()) {
            running=false; status.text="没有找到与研究目标匹配的已配置来源"
            toast("没有匹配来源。请检查研究目标，或选择扩大来源范围")
            save(); render(); return
        }
        val chosen=feeds
        save(); status.text="正在连接来源并并行搜集…"; render()
        val done=AtomicInteger(0); val found=java.util.Collections.synchronizedList(mutableListOf<ResearchEvidence>())
        val failures=java.util.Collections.synchronizedList(mutableListOf<String>())
        chosen.forEach { feed -> pool.execute {
            try {
                val items=FeedRepository.downloadAndParse(feed)
                items.forEach { item ->
                    val hay=(item.title+" "+item.summary).lowercase(Locale.ROOT)
                    if(matchesResearch(hay,terms)) {
                        val date=if(item.publishedAt>0L) SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT).format(Date(item.publishedAt)) else ""
                        found.add(ResearchEvidence(item.title,item.sourceNames.joinToString(" · "),item.link,date,item.summary))
                    }
                }
            } catch(e:Exception) { failures.add(feed.name+": "+(e.message?: "采集失败")) }
            val n=done.incrementAndGet()
            handler.post { if(!isFinishing) status.text="搜集进度：$n/${chosen.size} 个来源 · 命中 ${found.size} 条 · 失败 ${failures.size} 个" }
            if(n==chosen.size) handler.post {
                val old=t.evidence.associateBy{it.url}
                val seen=old.keys.toMutableSet()
                var added=0
                found.forEach { if(seen.add(it.url)) { t.evidence.add(0,it); added++ } }
                val successful=chosen.size-failures.size
                t.collected=successful>0 && t.evidence.isNotEmpty()
                save(); running=false
                status.text="搜集完成：新增 $added 条相关证据；来源成功 $successful/${chosen.size}；失败 ${failures.size}"
                render()
            }
        } }
    }
    private fun extractTerms(value:String):List<String> {
        val out=linkedSetOf<String>()
        Regex("[\\p{IsHan}]{2,}|[A-Za-z0-9]{2,}").findAll(value.lowercase(Locale.ROOT)).forEach { m ->
            val token=m.value
            if(token.first().code in 0x4e00..0x9fff) {
                if(token.length<=6) out.add(token)
                for(i in 0 until token.length-1) out.add(token.substring(i,i+2))
            } else out.add(token)
        }
        listOf("台湾海峡","台海","军机","军舰","军事活动","两岸","东海","南海","乌克兰","俄罗斯","地震","制裁").forEach { if(value.contains(it)) out.add(it) }
        val stop=setOf("近期","周边","情况","相关","最新","活动","分析","调查","发生","进行","有关","方面","以及","对于","之后","之前","一个","这个","那个","目前","最近","是否","为什么","如何","哪些","什么","在于","的")
        return out.filter { it.length>=2 && it !in stop }
    }
    private fun matchesResearch(text:String, terms:List<String>):Boolean {
        if(terms.isEmpty()) return false
        val matched=terms.count { term -> text.contains(term.lowercase(Locale.ROOT)) }
        val threshold=if(terms.size<=1) 1 else 2
        return matched>=threshold
    }
    private fun relevantFeed(name:String,q:String):Boolean {
        val s=q.lowercase(Locale.ROOT)
        val groups=listOf(
            listOf("taiwan","台湾","台海","两岸","海峡","中華民國","大陆委员会","中央社","straits times","mac.gov"),
            listOf("china","中国","北京","中共","新华社","国防部","外交部","chinafocus","chinanews"),
            listOf("military","军事","军机","军舰","defense","defence","isw","understandingwar","liveuamap"),
            listOf("ukraine","乌克兰","russia","俄罗斯","kremlin","president.gov.ua"),
            listOf("earthquake","地震","usgs","气象","灾害","weather")
        )
        return groups.any { group -> group.any { keyword -> s.contains(keyword) } && group.any { keyword -> name.contains(keyword) } }
    }
    private fun verifyPage() {
        val t=active()?:run{empty("请先建立研究目标");return}; heading("证据核验 · ${t.evidence.size} 条")
        info("每条证据都保留原始来源链接。以下核验状态是人工记录，不是系统自动核验；标记独立来源印证前，必须实际检查另一家独立来源，并把链接和依据写入核验说明。")
        t.evidence.forEach { e ->
            val c=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));setBackgroundColor(-1)}
            c.addView(txt(e.title,14,true,0xFF24364A.toInt())); c.addView(txt("${e.source} · ${e.date}",10,false,0xFF65778A.toInt()))
            c.addView(txt(e.summary.take(300),12,false,0xFF34465A.toInt()))
            c.addView(Button(this).apply{text="打开原始来源";isAllCaps=false;setOnClickListener{open(e.url)}})
            c.addView(Button(this).apply{text="人工核验标记：${e.status}（点击切换）";isAllCaps=false;setOnClickListener{ e.status=when(e.status){"待核验"->"独立来源印证";"独立来源印证"->"存在冲突";"存在冲突"->"无法确认";else->"待核验"}; t.verificationReviewed=false; t.completedStep=minOf(t.completedStep,1); t.assessment=""; t.gaps=""; t.indicators=""; save();render() }})
            val note=EditText(this).apply{hint="核验依据 / 第二来源链接 / 矛盾点";setText(e.note);minLines=2}
            c.addView(note); c.addView(Button(this).apply{text="保存核验说明";isAllCaps=false;setOnClickListener{e.note=note.text.toString();save();toast("已保存")}})
            body.addView(c); spacer()
        }
        button(if(t.verificationReviewed) "进入分析评估 →" else "完成本轮证据核验，进入分析 →") { if(t.evidence.isEmpty()){toast("当前没有证据，无法完成核验步骤");return@button}; val pending=t.evidence.count{it.status=="待核验"}; if(pending>0){toast("还有 $pending 条证据未标记核验结果，请逐条处理");return@button}; t.verificationReviewed=true; t.completedStep=maxOf(t.completedStep,2); save(); page=3; render() }
    }
    private fun analysisPage() {
        val t=active()?:run{empty("请先建立研究目标");return}
        if(!t.collected || !t.verificationReviewed || t.evidence.isEmpty()) { empty("分析阶段尚未收到已完成核验的证据。请先完成来源搜集和逐条人工核验。"); return }
        heading("分析与初步评估")
        val corroborated=t.evidence.count{it.status=="独立来源印证"}; val conflict=t.evidence.count{it.status=="存在冲突"}
        val sources=t.evidence.map{it.source}.distinct().size
        info("搜集命中：${t.evidence.size} 条；来源覆盖：${sources} 个；独立印证标记：${corroborated} 条；存在冲突：${conflict} 条；待核验：${t.evidence.count{it.status=="待核验"}} 条。")
        info("初步评估只统计真实采集记录和人工核验状态，不自动推断事实可信度。来源数量不等于独立来源数量。")
        val a=field("分析判断：已确认事实、主要趋势、可能解释与判断依据",4,t.assessment)
        val g=field("信息缺口：尚未回答的问题、缺少的来源或证据",3,t.gaps)
        val n=field("后续观察指标：下一步需要跟踪什么",3,t.indicators)
        button("保存分析并进入报告 →"){if(a.text.toString().isBlank()){toast("请先填写分析判断，再进入报告");return@button};t.assessment=a.text.toString();t.gaps=g.text.toString();t.indicators=n.text.toString();t.completedStep=maxOf(t.completedStep,3);save();page=4;render()}
    }
    private fun reportPage() {
        val t=active()?:run{empty("请先建立研究目标");return}
        if(t.completedStep<3 || t.assessment.isBlank()) { empty("报告阶段尚未收到已保存的分析判断。请先完成分析评估。"); return }
        heading("研究报告")
        val report=buildString {
            append("ATLAS OSINT 研究报告\n生成时间：").append(SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date())).append("\n\n")
            append("一、研究问题\n").append(t.question).append("\n研究范围：").append(t.scope).append("\n\n")
            append("二、搜集统计\n证据条数：").append(t.evidence.size).append("\n来源数：").append(t.evidence.map{it.source}.distinct().size).append("\n")
            append("三、证据清单\n")
            t.evidence.forEachIndexed{i,e->append(i+1).append(". ").append(e.title).append("\n来源：").append(e.source).append("\n时间：").append(e.date).append("\n状态：").append(e.status).append("\n摘要：").append(e.summary).append("\n原文：").append(e.url).append("\n核验说明：").append(e.note).append("\n\n")}
            append("四、分析判断\n").append(t.assessment).append("\n\n五、信息缺口\n").append(t.gaps).append("\n\n六、后续观察\n").append(t.indicators)
            append("\n\n方法说明：报告只包含本任务实际采集的来源记录及人工判断；未检索的领域不会被标记为已覆盖。")
        }
        val box=txt(report,12,false,0xFF26384B.toInt());box.setTextIsSelectable(true);cardView(box)
        button("复制 / 分享完整报告"){startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,report);putExtra(Intent.EXTRA_SUBJECT,"ATLAS OSINT 研究报告")},"导出报告"))}
        button("完成报告并进入后续跟踪 →"){t.completedStep=4;save();page=5;render()}
        button("返回分析评估"){page=3;render()}
    }
    private fun followUpPage() {
        val t=active()?:run{empty("请先建立研究目标");return}
        if(t.completedStep<4) { empty("后续跟踪尚未收到已完成的研究报告。请先完成报告。"); return }
        heading("后续跟踪与新需求")
        info("上一轮研究：${t.question}")
        info("尚未解决的信息缺口：${t.gaps.ifBlank{"未记录"}}")
        info("建议持续观察的指标：${t.indicators.ifBlank{"未记录"}}")
        val next=field("下一轮具体研究问题",3,if(t.gaps.isNotBlank()) t.gaps else "持续跟踪：${t.question}")
        val scope=field("下一轮范围 / 观察指标",3,t.indicators)
        button("创建下一轮任务 →"){if(next.text.toString().isBlank()){toast("请填写下一轮研究问题");return@button};tasks.add(ResearchTask(next.text.toString().trim(),scope.text.toString().trim()));selected=tasks.lastIndex;save();page=0;render()}
        button("返回本轮研究报告"){page=4;render()}
    }
    private fun buildReport(t:ResearchTask)=""
    private fun load(){try{val a=JSONArray(prefs.getString("tasks","[]"));for(i in 0 until a.length()){val o=a.getJSONObject(i);val t=ResearchTask(o.optString("q"),o.optString("s"));val es=o.optJSONArray("e")?:JSONArray();for(j in 0 until es.length()){val e=es.getJSONObject(j);t.evidence.add(ResearchEvidence(e.optString("t"),e.optString("s"),e.optString("u"),e.optString("d"),e.optString("x"),e.optString("v","待核验"),e.optString("n")))};t.assessment=o.optString("a");t.gaps=o.optString("g");t.indicators=o.optString("i");t.completedStep=o.optInt("step",-1);t.collected=o.optBoolean("collected",false);t.verificationReviewed=o.optBoolean("verified",false);tasks.add(t)};selected=prefs.getInt("selected",0).coerceIn(0,(tasks.size-1).coerceAtLeast(0))}catch(_:Exception){tasks.clear()}}
    private fun save(){val a=JSONArray();tasks.forEach{t->val o=JSONObject().put("q",t.question).put("s",t.scope).put("a",t.assessment).put("g",t.gaps).put("i",t.indicators).put("step",t.completedStep).put("collected",t.collected).put("verified",t.verificationReviewed);val es=JSONArray();t.evidence.forEach{e->es.put(JSONObject().put("t",e.title).put("s",e.source).put("u",e.url).put("d",e.date).put("x",e.summary).put("v",e.status).put("n",e.note))};o.put("e",es);a.put(o)};prefs.edit().putString("tasks",a.toString()).putInt("selected",selected).apply()}
    private fun field(h:String,l:Int,v:String="")=EditText(this).apply{hint=h;minLines=l;setText(v);textSize=13f;gravity=Gravity.TOP;setPadding(dp(10),dp(8),dp(10),dp(8));setBackgroundColor(-1);body.addView(this,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4);bottomMargin=dp(4)})}
    private fun heading(s:String){body.addView(txt(s,16,true,0xFF24364A.toInt()))}
    private fun info(s:String){body.addView(txt(s,12,false,0xFF586B7F.toInt()))}
    private fun txt(s:String,size:Int,b:Boolean,color:Int)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(b)setTypeface(null,Typeface.BOLD);setPadding(dp(3),dp(5),dp(3),dp(5))}
    private fun button(s:String,fn:()->Unit){body.addView(Button(this).apply{text=s;isAllCaps=false;setOnClickListener{fn()}},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(4);bottomMargin=dp(4)})}
    private fun card(title:String,detail:String,fn:()->Unit){val c=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));setBackgroundColor(-1);setOnClickListener{fn()}};c.addView(txt(title,13,true,0xFF26384B.toInt()));c.addView(txt(detail,11,false,0xFF65778A.toInt()));body.addView(c);spacer()}
    private fun cardView(v:TextView){val c=LinearLayout(this).apply{setPadding(dp(12),dp(10),dp(12),dp(10));setBackgroundColor(-1);addView(v)};body.addView(c)}
    private fun empty(s:String){info(s);button("返回研究目标"){page=0;render()}}
    private fun spacer(){body.addView(TextView(this),LinearLayout.LayoutParams(1,dp(7)))}
    private fun open(url:String){try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}catch(_:Exception){toast("无法打开来源链接")}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    override fun onDestroy(){pool.shutdownNow();super.onDestroy()}
}
