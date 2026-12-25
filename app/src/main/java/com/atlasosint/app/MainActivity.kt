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
        Source("台湾国防部·共军动态", listOf(
            Feed("CSV", "https://taiwanstraitwatch.org/data/daily.csv"),
            Feed("HTML", "https://www.mnd.gov.tw/news/plaactlist"),
            Feed("HTML", "https://www.mnd.gov.tw/en/news/PlaactList")
        )),
        Source("台湾海巡署", listOf(
            Feed("RSS", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999"),
            Feed("HTML", "https://www.cga.gov.tw/")
        )),
        Source("台湾总统府", listOf(Feed("RSS", "https://www.president.gov.tw/RSSNEWS.aspx"))),
        Source("台湾陆委会", listOf(Feed("RSS", "https://www.mac.gov.tw/OpenData.aspx?SN=02BEEFEAF49A5225"))),
        Source("台湾外交部", listOf(
            Feed("HTML", "https://en.mofa.gov.tw/News.aspx?n=1329&sms=272"),
            Feed("HTML", "https://en.mofa.gov.tw/News.aspx?n=1330&sms=274")
        )),
        Source("台湾国防安全研究院 INDSR", listOf(Feed("HTML", "https://indsr.org.tw/en/informationlist?uid=7"))),
        Source("台湾海洋委员会", listOf(Feed("HTML", "https://www.oac.gov.tw/en/home.jsp?id=247&parentpath=0,246"))),
        Source("中国国防部", listOf(
            Feed("HTML", "https://www.mod.gov.cn/gfbw/jsxd/rdjj_214095/index.html"),
            Feed("HTML", "https://www.mod.gov.cn/")
        )),
        Source("国务院台湾事务办公室", listOf(
            Feed("HTML", "https://www.gwytb.gov.cn/xwdt/xwfb/wyly/"),
            Feed("HTML", "https://www.gwytb.gov.cn/")
        )),
        Source("中国海警局", listOf(Feed("HTML", "https://www.ccg.gov.cn/"))),
        Source("日本防卫省", listOf(
            Feed("RSS", "https://www.mod.go.jp/j/rss/news.xml"),
            Feed("HTML", "https://www.mod.go.jp/j/press/")
        )),
        Source("日本统合幕僚监部", listOf(Feed("HTML", "https://www.mod.go.jp/js/press/index-en.html"))),
        Source("美国国防部", listOf(
            Feed("RSS", "https://www.defense.gov/news/rss/"),
            Feed("HTML", "https://www.defense.gov/News/")
        )),
        Source("美国印太司令部", listOf(Feed("HTML", "https://www.pacom.mil/Media/Press-Releases-and-Readouts/"))),
        Source("美国海军·台湾海峡", listOf(Feed("HTML", "https://www.navy.mil/Press-Office/Press-Releases/Tag/192163/taiwan/"))),
        Source("美国国务院", listOf(
            Feed("RSS", "https://www.state.gov/rss-feed/east-asia-and-the-pacific/feed/"),
            Feed("RSS", "https://www.state.gov/rss-feed/department-press-briefings/feed/")
        )),
        Source("Reuters 路透社", listOf(Feed("HTML", "https://www.reuters.com/world/asia-pacific/"))),
        Source("美联社 AP", listOf(Feed("HTML", "https://apnews.com/hub/taiwan"))),
        Source("中央社 CNA", listOf(
            Feed("RSS", "https://feeds.feedburner.com/rsscna/mainland"),
            Feed("RSS", "https://feeds.feedburner.com/rsscna/intworld"),
            Feed("HTML", "https://www.cna.com.tw/")
        )),
        Source("CSIS ChinaPower", listOf(
            Feed("HTML", "https://chinapower.csis.org/"),
            Feed("HTML", "https://chinapower.csis.org/tag/taiwan/")
        )),
        Source("RAND 台湾专题", listOf(Feed("HTML", "https://www.rand.org/topics/taiwan.html"))),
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
        trimStories()
    }
    private fun trimStories() {
        val kept = stories.values.groupBy { it.source }.values
            .flatMap { group -> group.sortedByDescending { dateEpoch(it.date) }.take(60) }
            .sortedByDescending { dateEpoch(it.date) }.take(600)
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
                    feed.kind == "CSV" -> csv(raw, src)
                    feed.kind == "RSS" || raw.trimStart().startsWith("<?xml") || raw.trimStart().startsWith("<rss") || raw.trimStart().startsWith("<feed") -> rss(raw, src, feed.url)
                    feed.kind == "JSON" || raw.trimStart().startsWith("{") || raw.trimStart().startsWith("[") -> jsonFeed(raw, src, feed.url)
                    else -> html(raw, src, feed.url)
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
                        if (t.length > 8 && relevant(t + " " + d)) {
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

    private fun jsonFeed(body:String,src:Source,page:String):List<Story> {
        val out = mutableListOf<Story>()
        try {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) collectJson(JSONArray(trimmed), src, page, out)
            else collectJson(JSONObject(trimmed), src, page, out)
        } catch (_: Exception) { }
        return out.distinctBy { key(it) }.take(100)
    }

    private fun collectJson(value:Any,src:Source,page:String,out:MutableList<Story>) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJson(value.opt(i) ?: continue, src, page, out)
            is JSONObject -> {
                val title = value.optString("headline").ifBlank { value.optString("title") }.ifBlank { value.optString("name") }
                val description = value.optString("description").ifBlank { value.optString("summary") }.ifBlank { value.optString("abstract") }
                val rawUrl = value.optString("url").ifBlank { value.optString("link") }
                val date = value.optString("datePublished").ifBlank { value.optString("published").ifBlank { value.optString("date") } }
                if (title.length > 8 && rawUrl.isNotBlank() && relevant(title + " " + description)) {
                    out.add(Story(clean(title), clean(description).take(1000), src.name, absolute(page, rawUrl), clean(date)))
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    if (child is JSONObject || child is JSONArray) collectJson(child, src, page, out)
                }
            }
        }
    }

        private fun html(body:String,src:Source,page:String):List<Story> {
        val doc = Jsoup.parse(body, page)
        val out = LinkedHashMap<String,Story>()

        fun add(titleRaw:String, summaryRaw:String, urlRaw:String, dateRaw:String) {
            val title = clean(titleRaw)
            val summary = clean(summaryRaw)
            val url = absolute(page, urlRaw.trim())
            if (title.length < 12 || !url.startsWith("http") || url == page || !relevant(title + " " + summary)) return
            val story = Story(title, summary.take(1000), src.name, url, clean(dateRaw))
            out[key(story)] = story
        }

        // Structured NewsArticle JSON-LD is usually more reliable than navigation links.
        for (script in doc.select("script[type=application/ld+json]")) {
            val raw = script.data().ifBlank { script.html() }
            try {
                val structured = mutableListOf<Story>()
                if (raw.trimStart().startsWith("[")) collectJson(JSONArray(raw), src, page, structured)
                else collectJson(JSONObject(raw), src, page, structured)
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
    private fun relevant(s:String):Boolean {
        val v = s.lowercase()
        val strongTerms = listOf(
            "taiwan", "taiwan strait", "cross-strait", "strait", "pla", "people's liberation army",
            "chinese aircraft", "chinese navy", "chinese coast guard", "south china sea", "east china sea",
            "senkaku", "diaoyu", "okinawa", "southwest islands", "philippines", "taipei",
            "coast guard", "taiwanese defense", "maritime security", "maritime law enforcement", "high seas patrol", "台海", "台湾", "台灣", "两岸", "中共", "解放军", "國軍",
            "国防", "國防", "海警", "军演", "軍演", "军机", "軍機", "军舰", "軍艦",
            "海峡", "海峽", "防衛", "东海", "南海", "台独", "統一"
        )
        return strongTerms.any { v.contains(it) }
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
