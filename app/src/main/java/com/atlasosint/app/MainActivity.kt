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
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class Feed(val kind: String, val url: String)
private data class Source(val name: String, val feeds: List<Feed>, val topicOnly: Boolean = false)
private data class Story(val title: String, val summary: String, val source: String, val url: String, val date: String) {
    fun json() = JSONObject().put("t", title).put("s", summary).put("n", source).put("u", url).put("d", date)
    companion object { fun read(o: JSONObject) = Story(o.optString("t"), o.optString("s"), o.optString("n"), o.optString("u"), o.optString("d")) }
}

class MainActivity : Activity() {
    private val pool = Executors.newFixedThreadPool(8)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("taiwan_timeline", MODE_PRIVATE) }
    private val stories = LinkedHashMap<String, Story>()
    private val states = LinkedHashMap<String, String>()
    private var busy = false
    private var status: TextView? = null
    private var progress: ProgressBar? = null
    private var progressLabel: TextView? = null
    private var list: LinearLayout? = null
    // Rebuilt source catalogue: dedicated Taiwan Strait sources plus regional primary sources.
    // Generic institutional feeds are strictly filtered for explicit Taiwan/cross-strait references.
    private val sources = listOf(
        Source("台湾国防部·共军动态", listOf(
            Feed("CSV", "https://taiwanstraitwatch.org/data/daily.csv"),
            Feed("HTML", "https://www.mnd.gov.tw/news/plaactlist"),
            Feed("HTML", "https://www.mnd.gov.tw/en/news/PlaactList")
        ), true),
        Source("台湾海巡署", listOf(
            Feed("RSS", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999"),
            Feed("RSS", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=10198&mp=999")
        )),
        Source("台湾总统府", listOf(Feed("RSS", "https://english.president.gov.tw/RSSNEWS.aspx"))),
        Source("台湾陆委会·两岸事务", listOf(
            Feed("RSS", "https://www.mac.gov.tw/OpenData.aspx?SN=02BEEFEAF49A5225")
        ), true),
        Source("台湾外交部·声明回应", listOf(
            Feed("RSS", "https://en.mofa.gov.tw/OpenData.aspx?SN=E57623EED610E7DF")
        )),
        Source("台湾外交部·新闻稿", listOf(
            Feed("RSS", "https://en.mofa.gov.tw/OpenData.aspx?SN=3273AA376FB01416")
        )),
        Source("台湾海洋委员会", listOf(
            Feed("HTML", "https://www.oac.gov.tw/en/home.jsp?id=247&parentpath=0,246")
        )),
        Source("台湾国防安全研究院 INDSR", listOf(
            Feed("HTML", "https://indsr.org.tw/en/focus?uid=7&pid=2964&typeid=42"),
            Feed("HTML", "https://indsr.org.tw/en/informationlist?uid=7")
        )),
        Source("台湾港务公司·跨海峡航线预报", listOf(
            Feed("CSV", "https://tpapim-es.twport.com.tw:8065/v1.0/TcsNetOpenApi/GetForecastData?fid=23")
        ), true),
        Source("中国国防部·东部战区", listOf(
            Feed("HTML", "https://www.mod.gov.cn/gfbw/wzll/dbzq/index.html"),
            Feed("HTML", "https://www.mod.gov.cn/gfbw/qwfb/index.html")
        )),
        Source("中国国台办", listOf(
            Feed("HTML", "https://www.gwytb.gov.cn/xwdt/xwfb/wyly/")
        ), true),
        Source("中国外交部·发言人谈话", listOf(
            Feed("HTML", "https://www.mfa.gov.cn/eng/xw/fyrbt/")
        )),
        Source("中国海警局", listOf(
            Feed("HTML", "https://www.ccg.gov.cn/")
        )),
        Source("日本防卫省", listOf(
            Feed("HTML", "https://www.mod.go.jp/en/press-release/"),
            Feed("HTML", "https://www.mod.go.jp/j/press/")
        )),
        Source("日本统合幕僚监部", listOf(
            Feed("HTML", "https://www.mod.go.jp/js/press/index-en.html")
        )),
        Source("日本外务省", listOf(
            Feed("HTML", "https://www.mofa.go.jp/press/release/index.html")
        )),
        Source("日本海上保安厅", listOf(
            Feed("HTML", "https://www.kaiho.mlit.go.jp/info/kouhou/")
        )),
        Source("美国国防部·War.gov", listOf(
            Feed("HTML", "https://www.war.gov/News/Releases/"),
            Feed("HTML", "https://www.war.gov/News/Press-Products/")
        )),
        Source("美国印太司令部", listOf(
            Feed("HTML", "https://www.pacom.mil/Media/Press-Releases-and-Readouts/")
        )),
        Source("美国海军·台湾专题", listOf(
            Feed("HTML", "https://www.navy.mil/Press-Office/Press-Releases/Tag/192163/taiwan/")
        )),
        Source("美国第七舰队", listOf(
            Feed("HTML", "https://www.c7f.navy.mil/Media/News/")
        )),
        Source("美国国务院·东亚太平洋", listOf(
            Feed("RSS", "https://www.state.gov/rss-feed/east-asia-and-the-pacific/feed/"),
            Feed("RSS", "https://www.state.gov/rss-feed/department-press-briefings/feed/")
        )),
        Source("美国国防安全合作局·对台军售", listOf(
            Feed("HTML", "https://www.dsca.mil/press-media/major-arms-sales")
        )),
        Source("菲律宾外交部", listOf(
            Feed("HTML", "https://dfa.gov.ph/dfa-news")
        )),
        Source("菲律宾国防部", listOf(
            Feed("HTML", "https://www.dnd.gov.ph/press-releases")
        )),
        Source("菲律宾武装部队", listOf(
            Feed("HTML", "https://www.afp.mil.ph/news")
        )),
        Source("菲律宾海岸警卫队", listOf(
            Feed("HTML", "https://coastguard.gov.ph/")
        )),
        Source("菲律宾西菲律宾海国家工作组公开声明", listOf(
            Feed("HTML", "https://pia.gov.ph/press-release/")
        )),
        Source("澳大利亚外交贸易部", listOf(
            Feed("HTML", "https://www.dfat.gov.au/news/media-release"),
            Feed("HTML", "https://www.dfat.gov.au/geo/taiwan/australia-taiwan-relationship")
        )),
        Source("澳大利亚国防部", listOf(
            Feed("HTML", "https://www.defence.gov.au/news-events/releases")
        )),
        Source("英国政府·台湾相关公告", listOf(
            Feed("HTML", "https://www.gov.uk/search/news?keywords=Taiwan")
        )),
        Source("欧盟对外行动署", listOf(
            Feed("HTML", "https://www.eeas.europa.eu/eeas/press-corner_en")
        )),
        Source("加拿大环球事务部", listOf(
            Feed("HTML", "https://www.canada.ca/en/global-affairs/news.html")
        )),
        Source("中央社 CNA", listOf(
            Feed("RSS", "https://feeds.feedburner.com/rsscna/mainland"),
            Feed("RSS", "https://feeds.feedburner.com/rsscna/intworld"),
            Feed("HTML", "https://www.cna.com.tw/")
        )),
        Source("Focus Taiwan·中央社英文版", listOf(
            Feed("HTML", "https://focustaiwan.tw/")
        )),
        Source("Reuters·台湾", listOf(
            Feed("HTML", "https://www.reuters.com/world/taiwan/")
        )),
        Source("美联社 AP·台湾", listOf(
            Feed("HTML", "https://apnews.com/hub/taiwan")
        )),
        Source("台湾新闻 Taiwan News", listOf(
            Feed("HTML", "https://www.taiwannews.com.tw/en/tag/Taiwan")
        )),
        Source("台北时报 Taipei Times", listOf(
            Feed("HTML", "https://www.taipeitimes.com/News/taiwan")
        )),
        Source("南华早报·台湾", listOf(
            Feed("HTML", "https://www.scmp.com/topics/taiwan")
        )),
        Source("BBC·亚洲新闻", listOf(
            Feed("RSS", "https://feeds.bbci.co.uk/news/world/asia/rss.xml")
        )),
        Source("Nikkei Asia·台湾", listOf(
            Feed("HTML", "https://asia.nikkei.com/Spotlight/Taiwan")
        )),
        Source("Al Jazeera·台湾", listOf(
            Feed("HTML", "https://www.aljazeera.com/tag/taiwan/")
        )),
        Source("DW·亚洲", listOf(
            Feed("HTML", "https://www.dw.com/en/asia/s-12756")
        )),
        Source("France 24·亚太", listOf(
            Feed("HTML", "https://www.france24.com/en/asia-pacific/")
        )),
        Source("CSIS ChinaPower·台湾", listOf(
            Feed("HTML", "https://chinapower.csis.org/tag/taiwan/"),
            Feed("HTML", "https://www.csis.org/regions/asia/taiwan")
        )),
        Source("RAND·台湾专题", listOf(
            Feed("HTML", "https://www.rand.org/topics/taiwan.html")
        )),
        Source("Taiwan Security Monitor·Substack", listOf(
            Feed("RSS", "https://taiwansecuritymonitor.substack.com/feed")
        ), true),
        Source("Taiwan Security Monitor·研究主页", listOf(
            Feed("HTML", "https://tsm.schar.gmu.edu/")
        ), true),
        Source("Taiwan Strait Risk Report", listOf(
            Feed("HTML", "https://taiwanrisk.com/")
        ), true),
        Source("美国海军学会 USNI·台湾海峡", listOf(
            Feed("RSS", "https://news.usni.org/tag/taiwan-strait/feed"),
            Feed("HTML", "https://news.usni.org/tag/taiwan")
        ), true),
        Source("澳大利亚战略政策研究所 ASPI", listOf(
            Feed("HTML", "https://www.aspistrategist.org.au/tag/taiwan/")
        )),
        Source("美国外交关系协会 CFR·台湾冲突追踪", listOf(
            Feed("HTML", "https://www.cfr.org/global-conflict-tracker/conflict/confrontation-over-taiwan/alerts")
        ), true),
        Source("Lowy Institute·台湾研究", listOf(
            Feed("HTML", "https://www.lowyinstitute.org/the-interpreter?keywords=Taiwan")
        )),
        Source("The Diplomat·台湾专题", listOf(
            Feed("HTML", "https://thediplomat.com/tag/taiwan/")
        )),
        Source("Brookings·台湾专题", listOf(
            Feed("HTML", "https://www.brookings.edu/topic/taiwan/")
        ))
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
        // Remove the previous source catalogue's cached timeline once, so retired sources do not remain visible.
        if (prefs.getInt("source_catalog_version", 0) < 3) {
            stories.clear()
            states.clear()
            prefs.edit().remove("stories").putInt("source_catalog_version", 3).apply()
            return
        }
        try { val a=JSONArray(prefs.getString("stories","[]")); for(i in 0 until a.length()) { val s=Story.read(a.getJSONObject(i)); stories[key(s)]=s } } catch (_:Exception) {}
        trimStories()
    }
    private fun trimStories() {
        val kept = stories.values.groupBy { it.source }.values
            .flatMap { group -> group.sortedByDescending { dateEpoch(it.date) }.take(60) }
            .sortedByDescending { dateEpoch(it.date) }.take(2000)
        stories.clear()
        kept.forEach { stories[key(it)] = it }
    }
    private fun save() { trimStories(); val a=JSONArray(); stories.values.forEach { a.put(it.json()) }; prefs.edit().putString("stories",a.toString()).apply() }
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
        val all = mutableListOf<Story>()
        val errors = mutableListOf<String>()
        val feedResults = mutableListOf<String>()
        for (feed in src.feeds) {
            try {
                val raw = get(feed.url)
                val found = when {
                    feed.kind == "CSV" && (raw.trimStart().startsWith("{") || raw.trimStart().startsWith("[")) -> jsonFeed(raw, src, feed.url, src.topicOnly)
                    feed.kind == "CSV" -> csv(raw, src, feed.url, src.topicOnly)
                    feed.kind == "RSS" || raw.trimStart().startsWith("<?xml") || raw.trimStart().startsWith("<rss") || raw.trimStart().startsWith("<feed") -> rss(raw, src, feed.url, src.topicOnly)
                    feed.kind == "JSON" || raw.trimStart().startsWith("{") || raw.trimStart().startsWith("[") -> jsonFeed(raw, src, feed.url, src.topicOnly)
                    else -> html(raw, src, feed.url, src.topicOnly)
                }
                all.addAll(found)
                feedResults.add(feed.kind + ":" + found.size)
                if (found.isEmpty()) errors.add(feed.url + "：页面可访问，但没有提取到相关报道")
            } catch (e: Exception) {
                val reason = e.message ?: e.javaClass.simpleName
                errors.add(feed.url + "：" + reason)
                feedResults.add(feed.kind + ":失败")
            }
        }
        val unique = all.distinctBy { key(it) }.take(160)
        return if (unique.isNotEmpty()) {
            val suffix = if (errors.isEmpty()) "" else "；另有 " + errors.size + " 个接口未取得报道"
            Pair(unique, "成功 · " + unique.size + " 条 · " + feedResults.joinToString("，") + suffix)
        } else {
            Pair(emptyList(), "失败 · " + (errors.firstOrNull() ?: "所有接口均未提取到相关报道") + " · " + feedResults.joinToString("，"))
        }
    }

        private fun get(address:String):String {
        val c=URL(address).openConnection() as HttpURLConnection
        c.requestMethod="GET"; c.connectTimeout=9000; c.readTimeout=12000; c.instanceFollowRedirects=true
        c.setRequestProperty("User-Agent","ATLAS-OSINT/1.0"); c.setRequestProperty("Accept","application/rss+xml, application/atom+xml, application/json, text/csv, text/html, */*")
        try { val code=c.responseCode; if(code !in 200..299) throw IllegalStateException("HTTP "+code); return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } } finally { c.disconnect() }
    }

    private fun csv(body:String,src:Source,feed:String,topicOnly:Boolean):List<Story> {
        val lines=body.lineSequence().filter { it.isNotBlank() }.toList()
        if(lines.size<2) return emptyList()
        val h=splitCsv(lines[0]).map { it.trim().trim('"').lowercase() }
        fun col(vararg names:String)=h.indexOfFirst { head -> names.any { head == it || head.contains(it) } }

        // Taiwan Strait Watch daily military activity data.
        val d=col("report_date")
        if(d>=0) {
            val air=col("pla_aircraft_sorties")
            val cross=col("crossed_or_entered")
            val ships=col("pla_navy_ships")
            val official=col("official_ships")
            val url=col("mnd_report_url")
            return lines.drop(1).takeLast(30).mapNotNull { line ->
                val row=splitCsv(line); if(row.size<=d) return@mapNotNull null
                val date=row[d]
                Story("台海周边军事活动数据 · "+date,
                    "台湾国防部每日公开数据：军机架次 "+at(row,air)+"；越中线/进入防空识别区 "+at(row,cross)+"；解放军海军舰艇 "+at(row,ships)+"；公务船 "+at(row,official)+"。数据整理来源：Taiwan Strait Watch。",
                    src.name, if(at(row,url).isBlank()) "https://taiwanstraitwatch.org/data/" else absolute(feed,at(row,url)), date)
            }
        }

        // Public cross-strait ferry schedule dataset from Taiwan International Ports Corporation.
        val ship=col("english ship name","chinese ship name","ship name")
        val arrival=col("scheduled arrival date","arrival date")
        val arrivalTime=col("scheduled arrival time","arrival time")
        val departure=col("scheduled departure date","departure date")
        val departureTime=col("scheduled departure time","departure time")
        if(ship>=0 && (arrival>=0 || departure>=0)) {
            return lines.drop(1).take(100).mapNotNull { line ->
                val row=splitCsv(line)
                val shipName=at(row,ship).ifBlank { "船名未提供" }
                val arriveDate=if(arrival>=0) at(row,arrival) else ""
                val arriveClock=if(arrivalTime>=0) at(row,arrivalTime) else ""
                val departDate=if(departure>=0) at(row,departure) else ""
                val departClock=if(departureTime>=0) at(row,departureTime) else ""
                val arrive=listOf(arriveDate,arriveClock).filter { it.isNotBlank() && it!="—" }.joinToString(" ")
                val depart=listOf(departDate,departClock).filter { it.isNotBlank() && it!="—" }.joinToString(" ")
                if(arrive.isBlank() && depart.isBlank()) return@mapNotNull null
                val summary="台湾港务公司公开跨海峡航线预报。船舶："+shipName+
                    "；预计抵达："+arrive.ifBlank { "未提供" }+"；预计离港："+depart.ifBlank { "未提供" }+
                    "；总吨位："+at(row,col("gross tonnage"))+"；泊位："+at(row,col("scheduled berth"))+
                    "；备注："+at(row,col("remarks"))
                Story("台北港跨海峡船舶预报 · "+shipName,summary,src.name,
                    "https://data.gov.tw/en/datasets/161493",arrive.ifBlank { depart })
            }
        }
        return emptyList()
    }
    private fun at(a:List<String>,i:Int)=if(i>=0&&i<a.size) a[i].trim() else "—"
    private fun splitCsv(s:String):List<String> { val out=mutableListOf<String>(); val b=StringBuilder(); var q=false; var i=0; while(i<s.length){ val c=s[i]; if(c=='"'){ if(q&&i+1<s.length&&s[i+1]=='"'){b.append('"');i++}else q=!q }else if(c==','&&!q){out.add(b.toString());b.setLength(0)}else b.append(c);i++ };out.add(b.toString());return out }

    private fun rss(body:String,src:Source,feed:String,topicOnly:Boolean):List<Story> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(body.reader())
        val out = mutableListOf<Story>()
        var inside = false
        var field = ""
        var title = StringBuilder()
        var link = StringBuilder()
        var desc = StringBuilder()
        var date = StringBuilder()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (event) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    val name = (parser.name ?: "").substringAfter(':').lowercase()
                    if (name == "item" || name == "entry") {
                        inside = true
                        field = ""
                        title = StringBuilder()
                        link = StringBuilder()
                        desc = StringBuilder()
                        date = StringBuilder()
                    } else if (inside) {
                        field = name
                        if (name == "link" && link.isEmpty()) {
                            val href = parser.getAttributeValue(null, "href")
                            val rel = parser.getAttributeValue(null, "rel")
                            if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate")) link.append(href)
                        }
                    }
                }
                org.xmlpull.v1.XmlPullParser.TEXT, org.xmlpull.v1.XmlPullParser.CDSECT, org.xmlpull.v1.XmlPullParser.ENTITY_REF -> {
                    if (inside) when (field) {
                        "title" -> title.append(parser.text ?: "")
                        "link" -> link.append(parser.text ?: "")
                        "description", "summary", "content", "encoded" -> desc.append(parser.text ?: "")
                        "pubdate", "published", "updated", "date", "issued" -> date.append(parser.text ?: "")
                    }
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    val name = (parser.name ?: "").substringAfter(':').lowercase()
                    if (inside && (name == "item" || name == "entry")) {
                        val t = clean(title.toString())
                        val d = clean(desc.toString())
                        if (t.length > 8 && relevant(t + " " + d, topicOnly)) {
                            out.add(Story(t, d.take(1000), src.name, absolute(feed, link.toString().trim()), clean(date.toString())))
                        }
                        inside = false
                        field = ""
                    } else if (inside) field = ""
                }
            }
            event = parser.nextToken()
        }
        return out.distinctBy { key(it) }.take(100)
    }

    private fun jsonFeed(body:String,src:Source,page:String,topicOnly:Boolean):List<Story> {
        val out = mutableListOf<Story>()
        try {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) collectJson(JSONArray(trimmed), src, page, out, topicOnly)
            else collectJson(JSONObject(trimmed), src, page, out, topicOnly)
        } catch (_: Exception) { }
        return out.distinctBy { key(it) }.take(100)
    }

    private fun collectJson(value:Any,src:Source,page:String,out:MutableList<Story>,topicOnly:Boolean) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJson(value.opt(i) ?: continue, src, page, out, topicOnly)
            is JSONObject -> {
                val title = value.optString("headline").ifBlank { value.optString("title") }.ifBlank { value.optString("name") }
                val description = value.optString("description").ifBlank { value.optString("summary") }.ifBlank { value.optString("abstract") }
                val rawUrl = value.optString("url").ifBlank { value.optString("link") }
                val date = value.optString("datePublished").ifBlank { value.optString("published").ifBlank { value.optString("date") } }
                if (title.length > 8 && rawUrl.isNotBlank() && relevant(title + " " + description, topicOnly)) {
                    out.add(Story(clean(title), clean(description).take(1000), src.name, absolute(page, rawUrl), clean(date)))
                } else {
                    val shipName=value.optString("EnglishShipName").ifBlank { value.optString("English Ship Name") }
                        .ifBlank { value.optString("ChineseShipName") }.ifBlank { value.optString("Chinese Ship Name") }
                    if(shipName.isNotBlank()) {
                        val arrive=value.optString("ScheduledArrivalDate").ifBlank { value.optString("Scheduled Arrival Date") }+
                            " "+value.optString("ScheduledArrivalTime").ifBlank { value.optString("Scheduled Arrival Time") }
                        val depart=value.optString("ScheduledDepartureDate").ifBlank { value.optString("Scheduled Departure Date") }+
                            " "+value.optString("ScheduledDepartureTime").ifBlank { value.optString("Scheduled Departure Time") }
                        val details="台湾港务公司公开跨海峡航线预报。船舶："+shipName+
                            "；预计抵达："+arrive+"；预计离港："+depart+
                            "；总吨位："+value.optString("GrossTonnage")+"；泊位："+value.optString("ScheduledBerth")+
                            "；备注："+value.optString("Remarks")
                        out.add(Story("台北港跨海峡船舶预报 · "+shipName,clean(details).take(1000),src.name,
                            "https://data.gov.tw/en/datasets/161493",arrive))
                    }
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    if (child is JSONObject || child is JSONArray) collectJson(child, src, page, out, topicOnly)
                }
            }
        }
    }

        private fun html(body:String,src:Source,page:String,topicOnly:Boolean):List<Story> {
        val doc = Jsoup.parse(body, page)
        val out = LinkedHashMap<String,Story>()

        fun add(titleRaw:String, summaryRaw:String, urlRaw:String, dateRaw:String) {
            val title = clean(titleRaw)
            val summary = clean(summaryRaw)
            val url = absolute(page, urlRaw.trim())
            if (title.length < 12 || !url.startsWith("http") || url == page || !relevant(title + " " + summary, topicOnly)) return
            val story = Story(title, summary.take(1000), src.name, url, clean(dateRaw))
            out[key(story)] = story
        }

        // Structured NewsArticle JSON-LD is usually more reliable than navigation links.
        for (script in doc.select("script[type=application/ld+json]")) {
            val raw = script.data().ifBlank { script.html() }
            try {
                val structured = mutableListOf<Story>()
                if (raw.trimStart().startsWith("[")) collectJson(JSONArray(raw), src, page, structured, topicOnly)
                else collectJson(JSONObject(raw), src, page, structured, topicOnly)
                structured.forEach { out[key(it)] = it }
            } catch (_: Exception) { }
        }

        // Prefer article containers and headings, then inspect remaining links as a fallback.
        val anchors = doc.select("article a[href], main a[href], [role=main] a[href], h1 a[href], h2 a[href], h3 a[href], a[href]")
        for (a in anchors) {
            if (out.size >= 100) break
            val rawTitle = a.attr("title").ifBlank { a.text() }
            val dateInTitle = Regex("""(?:1\d{2}|20\d{2})[./-]\d{1,2}[./-]\d{1,2}""").find(rawTitle)
            val title = if (dateInTitle != null) rawTitle.replace(dateInTitle.value, " ") else rawTitle
            val href = a.absUrl("href")
            val container = a.closest("article") ?: a.parent()
            val summary = container?.selectFirst("p")?.text().orEmpty()
            val date = container?.selectFirst("time[datetime]")?.attr("datetime")
                ?.ifBlank { container.selectFirst("time")?.text().orEmpty() }
                ?.ifBlank { dateInTitle?.value.orEmpty() }
                ?: dateInTitle?.value.orEmpty()
            add(title, summary, href, date)
        }
        return out.values.toList()
    }

        private fun clean(s:String) = Jsoup.parse(s).text().replace(Regex("""\s+"""), " ").trim()
    private fun relevant(s:String,topicOnly:Boolean=false):Boolean {
        if(topicOnly) return true
        val v=s.lowercase()
        val terms=listOf(
            // Explicit Taiwan Strait and cross-strait security/political context.
            "taiwan strait", "strait of taiwan", "cross-strait", "cross strait",
            "china-taiwan", "china taiwan", "beijing-taipei", "taipei-beijing",
            "taiwan military", "taiwan defense", "taiwan defence", "taiwan armed forces",
            "taiwan navy", "taiwan air force", "taiwan coast guard", "taiwan arms",
            "arms sales to taiwan", "taiwan blockade", "taiwan invasion", "taiwan contingency",
            "taiwan independence", "taiwan reunification", "taiwan election", "taiwan president",
            "taiwan relations", "taiwan policy", "taiwan affairs", "taiwan security",
            "taiwan exercise", "around taiwan", "near taiwan", "east of taiwan",
            "taiwan adiz", "air defense identification zone", "taiwan median line",
            "pla aircraft taiwan", "pla drills around taiwan",
            // Simplified/Traditional Chinese cross-strait terms.
            "台海", "台湾海峡", "臺灣海峽", "台灣海峽", "两岸关系", "兩岸關係",
            "两岸", "兩岸", "对台军售", "對台軍售", "东部战区", "東部戰區",
            "台岛周边", "台島周邊", "台岛", "台島", "台独", "台獨", "反分裂",
            "统一台湾", "統一台灣", "台海军演", "台海軍演", "台海演习", "台海演習",
            "台湾军事", "臺灣軍事", "台灣軍事", "台湾防务", "臺灣防務", "台灣防務",
            "台湾海巡", "台灣海巡", "金门海域", "金門海域", "马祖海域", "馬祖海域",
            "金门", "金門", "马祖", "馬祖",
            // Japanese and Korean topic terms.
            "台湾有事", "台湾周辺", "台湾問題", "中台関係", "台湾防衛", "台湾軍",
            "대만해협", "양안관계", "대만 군사", "중국 대만"
        )
        return terms.any { v.contains(it) }
    }
    private fun dateEpoch(value:String):Long {
        if (value.isBlank()) return 0L
        try { return java.time.Instant.parse(value).toEpochMilli() } catch (_:Exception) { }
        try { return java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() } catch (_:Exception) { }
        val roc = Regex("""^(\d{2,3})[./-](\d{1,2})[./-](\d{1,2})""").find(value.trim())
        if (roc != null) {
            val year = roc.groupValues[1].toIntOrNull() ?: 0
            val month = roc.groupValues[2].toIntOrNull() ?: 0
            val day = roc.groupValues[3].toIntOrNull() ?: 0
            if (year in 1..200 && month in 1..12 && day in 1..31) {
                return java.util.Calendar.getInstance().apply {
                    set(year + 1911, month - 1, day, 12, 0, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
        }
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd HH:mm:ss", "yyyy.MM.dd", "MMM dd, yyyy")
        for (format in formats) try { return SimpleDateFormat(format, Locale.US).parse(value)?.time ?: 0L } catch (_:Exception) { }
        return 0L
    }

        private fun absolute(base:String,path:String)=try{URL(URL(base),path).toString()}catch(_:Exception){path}

    private fun render() {
        val box = list ?: return
        box.removeAllViews()
        box.addView(txt("本轮来源状态 · " + states.size + "/" + sources.size, 17f))
        sources.forEach { src ->
            val st = states[src.name] ?: "等待刷新"
            val color = if (st.startsWith("成功")) 0xFF28734A.toInt() else 0xFF9A5B32.toInt()
            box.addView(txt(src.name + " · " + st, 12f, color))
        }
        box.addView(txt("消息时间线 · " + stories.size + " 条", 17f))
        if (stories.isEmpty()) {
            box.addView(txt("暂无匹配消息。先查看上方各来源的采集状态和失败原因。", 14f, 0xFF687386.toInt()))
            return
        }
        stories.values.sortedByDescending { dateEpoch(it.date) }.take(300).forEach { story ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 9, 0, 9)
            }
            card.addView(txt(story.title, 16f))
            if (story.summary.isNotBlank()) card.addView(txt(story.summary, 13f, 0xFF596579.toInt()))
            card.addView(txt(story.source + " · " + if (story.date.isBlank()) "时间未提供" else story.date, 11f, 0xFF7A8494.toInt()))
            card.addView(txt(story.url, 11f, 0xFF245A9A.toInt()).apply {
                setOnClickListener {
                    try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(story.url))) } catch (_: Exception) { }
                }
            })
            box.addView(card)
            box.addView(View(this).apply { setBackgroundColor(0xFFE2E6EC.toInt()) }, LinearLayout.LayoutParams(-1, 1))
        }
    }
}
