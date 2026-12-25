package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

private data class Feed(val kind: String, val url: String)
private data class Source(val name: String, val feeds: List<Feed>)
private data class Story(val title: String, val summary: String, val source: String, val url: String, val date: String) {
    fun json() = JSONObject().put("t", title).put("s", summary).put("n", source).put("u", url).put("d", date)
    companion object { fun read(o: JSONObject) = Story(o.optString("t"), o.optString("s"), o.optString("n"), o.optString("u"), o.optString("d")) }
}

class MainActivity : Activity() {
    private val pool = Executors.newFixedThreadPool(4)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("taiwan_timeline", MODE_PRIVATE) }
    private val stories = LinkedHashMap<String, Story>()
    private val states = LinkedHashMap<String, String>()
    private var busy = false
    private var status: TextView? = null
    private var progress: ProgressBar? = null
    private var progressLabel: TextView? = null
    private var list: LinearLayout? = null
    private val terms = listOf("taiwan", "taiwan strait", "cross-strait", "strait", "pla", "china", "chinese", "military", "defen", "coast guard", "maritime", "indo-pacific", "exercise", "drill", "aircraft", "navy", "vessel", "ship", "security", "台海", "台湾", "台灣", "两岸", "中共", "解放军", "国防", "國防", "海警", "军演", "軍演", "军机", "軍機", "军舰", "軍艦", "海峡", "海峽", "防衛", "东海", "南海")
    private val sources = listOf(
        Source("台湾国防部·共军动态结构化数据", listOf(Feed("CSV", "https://taiwanstraitwatch.org/data/daily.csv"), Feed("HTML", "https://www.mnd.gov.tw/newslist"))),
        Source("台湾海巡署", listOf(Feed("RSS", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999"), Feed("HTML", "https://www.cga.gov.tw/"))),
        Source("中国国防部", listOf(Feed("HTML", "https://www.mod.gov.cn/gfbw/jsxd/rdjj_214095/index.html"), Feed("HTML", "https://www.mod.gov.cn/"))),
        Source("国务院台湾事务办公室", listOf(Feed("HTML", "https://www.gwytb.gov.cn/xwdt/xwfb/wyly/"), Feed("HTML", "https://www.gwytb.gov.cn/"))),
        Source("中国海警局", listOf(Feed("HTML", "https://www.ccg.gov.cn/"))),
        Source("日本防卫省", listOf(Feed("RSS", "https://www.mod.go.jp/j/rss/news.xml"), Feed("HTML", "https://www.mod.go.jp/j/press/"))),
        Source("美国国防部", listOf(Feed("RSS", "https://www.defense.gov/news/rss/"), Feed("HTML", "https://www.defense.gov/News/"))),
        Source("Reuters 路透社", listOf(Feed("HTML", "https://www.reuters.com/world/asia-pacific/"))),
        Source("美联社 AP", listOf(Feed("HTML", "https://apnews.com/hub/taiwan"))),
        Source("中央社 CNA", listOf(Feed("RSS", "https://feeds.feedburner.com/rsscna/mainland"), Feed("RSS", "https://feeds.feedburner.com/rsscna/intworld"), Feed("HTML", "https://www.cna.com.tw/"))),
        Source("CSIS ChinaPower", listOf(Feed("HTML", "https://chinapower.csis.org/"))),
        Source("Taiwan Security Monitor", listOf(Feed("HTML", "https://tsm.schar.gmu.edu/")))
    )

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); load(); home() }
    override fun onDestroy() { pool.shutdownNow(); super.onDestroy() }
    private fun txt(s: String, size: Float = 14f, color: Int = 0xFF253047.toInt()) = TextView(this).apply { text=s; textSize=size; setTextColor(color); setPadding(0,7,0,7) }
    private fun page() = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,18,24,18); setBackgroundColor(0xFFF7F8FA.toInt()) }

    private fun home() {
        val p=page().apply { gravity=Gravity.CENTER }
        p.addView(txt("ATLAS OSINT",26f)); p.addView(txt("公开信息时间线",16f,0xFF596579.toInt()))
        p.addView(txt("台海局势",20f,0xFF245A9A.toInt()).apply { gravity=Gravity.CENTER; setPadding(28,28,28,28); setOnClickListener { messages() } })
        setContentView(p)
    }

    private fun messages() {
        val p=page()
        p.addView(txt("‹ 返回首页",14f,0xFF245A9A.toInt()).apply { setOnClickListener { home() } })
        p.addView(txt("台海局势 · 消息列表",22f))
        p.addView(txt("内置 " + sources.size + " 个来源 · API/结构化数据优先 → RSS/Atom → 网页解析",12f,0xFF687386.toInt()))
        p.addView(Button(this).apply { text=if (busy) "正在刷新…" else "高速刷新"; isEnabled=!busy; setOnClickListener { refresh() } })
        status=txt(if (busy) "正在采集…" else "已保存 " + stories.size + " 条消息",13f); p.addView(status)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=sources.size; progress=states.size }; p.addView(progress)
        progressLabel=txt("来源进度：" + states.size + "/" + sources.size,12f); p.addView(progressLabel)
        val sc=ScrollView(this); list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }; sc.addView(list)
        p.addView(sc,LinearLayout.LayoutParams(-1,0,1f)); setContentView(p)
        render()
        if (!busy && stories.isEmpty() && states.isEmpty()) refresh()
    }

    private fun load() {
        try { val a=JSONArray(prefs.getString("stories","[]")); for(i in 0 until a.length()) { val s=Story.read(a.getJSONObject(i)); stories[key(s)]=s } } catch (_:Exception) {}
    }
    private fun save() { val a=JSONArray(); stories.values.forEach { a.put(it.json()) }; prefs.edit().putString("stories",a.toString()).apply() }
    private fun key(s:Story)=if(s.url.isNotBlank()) s.url.trim().lowercase() else (s.source+"|"+s.title).lowercase()

    private fun refresh() {
        if(busy) return
        busy=true; states.clear(); messages()
        val done=AtomicInteger(0)
        sources.forEach { src -> pool.execute {
            val result=collect(src)
            ui.post {
                result.first.forEach { stories[key(it)]=it }; states[src.name]=result.second; save()
                val n=done.incrementAndGet(); progress?.progress=n; progressLabel?.text="来源进度："+n+"/"+sources.size
                status?.text="完成 "+n+"/"+sources.size+" 个来源 · 已保存 "+stories.size+" 条"
                render()
                if(n==sources.size) { busy=false; status?.text="本轮刷新完成 · "+states.values.count { it.startsWith("成功") }+" 个来源成功 · 共 "+stories.size+" 条"; messages() }
            }
        } }
    }

    private fun collect(src:Source):Pair<List<Story>,String> {
        var err="没有匹配条目"
        for(feed in src.feeds) try {
            val raw=get(feed.url)
            val found=when(feed.kind) { "CSV"->csv(raw,src); "RSS"->rss(raw,src,feed.url); else->html(raw,src,feed.url) }
            if(found.isNotEmpty()) return Pair(found, "成功 · "+feed.kind+" · "+found.size+" 条")
            err=feed.kind+"返回内容但没有匹配条目"
        } catch(e:Exception) { err=feed.kind+"失败："+(e.message ?: "未知错误") }
        return Pair(emptyList(), "失败 · "+err)
    }

    private fun get(address:String):String {
        val c=URL(address).openConnection() as HttpURLConnection
        c.requestMethod="GET"; c.connectTimeout=9000; c.readTimeout=12000; c.instanceFollowRedirects=true
        c.setRequestProperty("User-Agent","ATLAS-OSINT/1.0"); c.setRequestProperty("Accept","application/rss+xml, application/atom+xml, application/json, text/csv, text/html, */*")
        try { val code=c.responseCode; if(code !in 200..299) throw IllegalStateException("HTTP "+code); return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } } finally { c.disconnect() }
    }

    private fun csv(body:String,src:Source):List<Story> {
        val lines=body.lineSequence().filter { it.isNotBlank() }.toList(); if(lines.size<2) return emptyList()
        val h=lines[0].split(","); val d=h.indexOf("report_date"); if(d<0) return emptyList()
        val air=h.indexOf("pla_aircraft_sorties"); val cross=h.indexOf("crossed_or_entered"); val ships=h.indexOf("pla_navy_ships"); val official=h.indexOf("official_ships"); val url=h.indexOf("mnd_report_url")
        return lines.drop(1).takeLast(30).mapNotNull { line ->
            val c=splitCsv(line); if(c.size<=d) return@mapNotNull null
            val date=c[d]; val link=at(c,url).ifBlank { "https://taiwanstraitwatch.org/data/" }
            Story("台海周边军事活动数据 · "+date,"台湾国防部每日公开数据：军机架次 "+at(c,air)+"；越中线/进入防空识别区 "+at(c,cross)+"；解放军海军舰艇 "+at(c,ships)+"；公务船 "+at(c,official)+"。结构化数据整理方：Taiwan Strait Watch。",src.name,link,date)
        }
    }
    private fun at(a:List<String>,i:Int)=if(i>=0&&i<a.size) a[i].trim() else "—"
    private fun splitCsv(s:String):List<String> { val out=mutableListOf<String>(); val b=StringBuilder(); var q=false; var i=0; while(i<s.length){ val c=s[i]; if(c=='"'){ if(q&&i+1<s.length&&s[i+1]=='"'){b.append('"');i++}else q=!q }else if(c==','&&!q){out.add(b.toString());b.setLength(0)}else b.append(c);i++ };out.add(b.toString());return out }

    private fun rss(body:String,src:Source,feed:String):List<Story> {
        val p=XmlPullParserFactory.newInstance().newPullParser(); p.setInput(body.reader())
        val out=mutableListOf<Story>(); var inside=false; var tag=""; var title=""; var link=""; var desc=""; var date=""; var e=p.eventType
        while(e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when(e) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> { val n=p.name.lowercase(); if(n=="item"||n=="entry"){inside=true;title="";link="";desc="";date=""}else if(inside){tag=n;if(n=="link"&&link.isBlank()) link=p.getAttributeValue(null,"href") ?: ""} }
                org.xmlpull.v1.XmlPullParser.TEXT,org.xmlpull.v1.XmlPullParser.CDSECT -> if(inside) when(tag){"title"->title+=p.text;"link"->link+=p.text;"description","summary","content","encoded"->desc+=p.text;"pubdate","published","updated","date"->date+=p.text}
                org.xmlpull.v1.XmlPullParser.END_TAG -> { val n=p.name.lowercase(); if(inside&&(n=="item"||n=="entry")){val t=clean(title);if(t.length>8&&relevant(t+" "+clean(desc)))out.add(Story(t,clean(desc).take(800),src.name,absolute(feed,link.trim()),clean(date)));inside=false};tag="" }
            };e=p.nextToken()
        }
        return out.distinctBy { key(it) }.take(80)
    }

    private fun html(body:String,src:Source,page:String):List<Story> {
        val m=Pattern.compile("""(?is)<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""").matcher(body)
        val out=LinkedHashMap<String,Story>()
        while(m.find()&&out.size<80){val title=clean(m.group(2)?: "");if(title.length<12||!relevant(title))continue
            val link=absolute(page,m.group(1)?: "");if(!link.startsWith("http")||link==page)continue
            val s=Story(title,"",src.name,link,"");out[key(s)]=s}
        return out.values.toList()
    }
    private fun clean(s:String)=s.replace(Regex("""(?is)<script.*?</script>|<style.*?</style>""")," ").replace(Regex("""(?is)<[^>]+>""")," ").replace("&nbsp;"," ").replace("&amp;","&").replace("&quot;","\"").replace(Regex("""\s+""")," ").trim()
    private fun relevant(s:String):Boolean { val v=s.lowercase();return terms.any { v.contains(it.lowercase()) } }
    private fun absolute(base:String,path:String)=try{URL(URL(base),path).toString()}catch(_:Exception){path}

    private fun render() {
        val box=list?:return;box.removeAllViews()
        if(stories.isEmpty())box.addView(txt("暂无匹配消息。刷新结束后会显示每个来源的成功数量或失败原因。",14f,0xFF687386.toInt()))
        stories.values.sortedByDescending { it.date }.take(300).forEach { s ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(0,9,0,9) }
            card.addView(txt(s.title,16f));if(s.summary.isNotBlank())card.addView(txt(s.summary,13f,0xFF596579.toInt()))
            card.addView(txt(s.source+" · "+if(s.date.isBlank())"时间未提供" else s.date,11f,0xFF7A8494.toInt()))
            card.addView(txt(s.url,11f,0xFF245A9A.toInt()).apply { setOnClickListener { try{startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(s.url)))}catch(_:Exception){} } })
            box.addView(card);box.addView(View(this).apply{setBackgroundColor(0xFFE2E6EC.toInt())},LinearLayout.LayoutParams(-1,1))
        }
        if(states.isNotEmpty()){box.addView(txt("来源状态",17f));sources.forEach { src->val st=states[src.name]?: "等待中";box.addView(txt(src.name+" · "+st,12f,if(st.startsWith("成功"))0xFF28734A.toInt() else 0xFF9A5B32.toInt()))}}
    }
}
