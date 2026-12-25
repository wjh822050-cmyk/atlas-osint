package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Xml
import android.view.View
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private data class NewsItem(val title:String,val summary:String,val link:String,val published:Long,val category:String,val guid:String,val publisher:String="中央通訊社")
private data class FeedResult(val category:String,val items:List<NewsItem>,val error:String?=null)

class MainActivity : Activity() {
    companion object {
        private const val MAX_SOURCE_TASKS = 1000
        private const val MAX_CONCURRENT_REQUESTS = 8
        private const val MAX_REQUESTS_PER_HOST = 3
    }
    private val executor = ThreadPoolExecutor(
        MAX_CONCURRENT_REQUESTS,
        MAX_CONCURRENT_REQUESTS,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue<Runnable>(MAX_SOURCE_TASKS - MAX_CONCURRENT_REQUESTS),
        ThreadPoolExecutor.AbortPolicy()
    )
    private val hostPermits = ConcurrentHashMap<String, Semaphore>()
    private val feeds=listOf(
        "政治" to "https://feeds.feedburner.com/rsscna/politics",
        "國際" to "https://feeds.feedburner.com/rsscna/intworld",
        "兩岸" to "https://feeds.feedburner.com/rsscna/mainland",
        "產經證券" to "https://feeds.feedburner.com/rsscna/finance",
        "科技" to "https://feeds.feedburner.com/rsscna/technology",
        "生活" to "https://feeds.feedburner.com/rsscna/lifehealth",
        "社會" to "https://feeds.feedburner.com/rsscna/social",
        "地方" to "https://feeds.feedburner.com/rsscna/local",
        "文化" to "https://feeds.feedburner.com/rsscna/culture",
        "運動" to "https://feeds.feedburner.com/rsscna/sport",
        "娛樂" to "https://feeds.feedburner.com/rsscna/stars",
        "English · Reuters" to "https://news.google.com/rss/search?q=site%3Areuters.com&hl=en-US&gl=US&ceid=US%3Aen",
        "English · AP" to "https://flipboard.com/@AssociatedPress.rss",
        "简体中文 · 新华网" to "https://news.google.com/rss/search?q=site%3Anews.cn&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans",
        "Español · Agencia EFE" to "https://news.google.com/rss/search?q=site%3Aefe.com&hl=es&gl=ES&ceid=ES%3Aes",
    )
    private val articles=LinkedHashMap<String,NewsItem>()
    private lateinit var status:TextView
    private lateinit var progress:ProgressBar
    private lateinit var refreshButton:Button
    private lateinit var list:LinearLayout
    private var completed=0
    private var succeeded=0
    private var failed=0
    private var roundNew=0

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        loadSaved()
        buildScreen()
        renderArticles()
        status.text=if(articles.isEmpty()) "尚未採集，點擊手動刷新" else "已載入本機保存的 "+articles.size+" 則報導"
    }

    private fun buildScreen() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,18,20,12); setBackgroundColor(0xFFF5F7FA.toInt()) }
        root.addView(TextView(this).apply { text="ATLAS OSINT"; textSize=23f; setTypeface(null,Typeface.BOLD); setTextColor(0xFF172033.toInt()) })
        root.addView(TextView(this).apply { text="中央社繁中｜Reuters、AP 英文｜新华网简体中文｜EFE 西班牙语"; textSize=15f; setPadding(0,5,0,14); setTextColor(0xFF42516A.toInt()) })
        refreshButton=Button(this).apply { text="手動刷新全部 15 個來源（中央社 11 類 + Reuters、AP、新华网、EFE）"; setOnClickListener { refreshAll() } }
        root.addView(TextView(this).apply {
            text = "採集引擎容量：最多 1000 個來源任務｜全局同時請求：8｜單站同時請求：3"
            textSize = 11f
            setTextColor(0xFF667085.toInt())
            setPadding(0, 3, 0, 8)
        })
        root.addView(refreshButton)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=feeds.size; progress=0; visibility=View.GONE }
        root.addView(progress)
        status=TextView(this).apply { textSize=12f; setTextColor(0xFF596579.toInt()); setPadding(0,8,0,10) }
        root.addView(status)
        val scroll=ScrollView(this)
        list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
    }

    private fun refreshAll() {
        if (feeds.size > MAX_SOURCE_TASKS) {
            status.text = "來源數量超出上限：最多支援 $MAX_SOURCE_TASKS 個來源任務。"
            return
        }
        refreshButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        completed = 0
        succeeded = 0
        failed = 0
        roundNew = 0
        status.text = "正在排程 ${feeds.size} 個來源｜全局並行上限 ${MAX_CONCURRENT_REQUESTS}"
        val results = Collections.synchronizedList(mutableListOf<FeedResult>())

        feeds.forEach { (category, feedUrl) ->
            try {
                executor.execute {
                    val result = try {
                        val items = fetchFeedWithRetry(category, feedUrl)
                        if (items.isEmpty()) {
                            FeedResult(category, emptyList(), "HTTP 成功但未解析到新聞條目")
                        } else {
                            FeedResult(category, items)
                        }
                    } catch (e: Exception) {
                        FeedResult(category, emptyList(), e.message ?: e.javaClass.simpleName)
                    }
                    results.add(result)

                    runOnUiThread {
                        completed++
                        if (result.error == null) succeeded++ else failed++
                        result.items.forEach { item ->
                            val key = item.guid.ifBlank { item.link }
                            if (key.isNotBlank()) {
                                if (!articles.containsKey(key)) roundNew++
                                articles[key] = item
                            }
                        }
                        progress.progress = completed
                        status.text = "採集進度 $completed/${feeds.size}｜成功 $succeeded｜失敗 $failed｜本輪新增 $roundNew"
                        if (completed % 3 == 0 || completed == feeds.size) renderArticles()

                        if (completed == feeds.size) {
                            persist()
                            refreshButton.isEnabled = true
                            val errors = results.filter { it.error != null }
                                .joinToString("；") { it.category + ": " + it.error }
                            status.text = "本輪完成：成功 $succeeded/${feeds.size}，失敗 $failed，新增 $roundNew，累計 ${articles.size} 則。" +
                                if (errors.isNotBlank()) "\\n失敗來源：" + errors else " 全部來源均取得有效條目。"
                        }
                    }
                }
            } catch (e: RejectedExecutionException) {
                completed++
                failed++
                progress.progress = completed
                status.text = "任務排程拒絕來源：${e.message ?: "佇列已滿"}｜失敗 $failed"
                if (completed == feeds.size) refreshButton.isEnabled = true
            }
        }
    }

    private fun fetchFeedWithRetry(category: String, feedUrl: String): List<NewsItem> {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                return fetchFeed(category, feedUrl)
            } catch (e: Exception) {
                lastError = e
                if (attempt < 2) {
                    try {
                        Thread.sleep(600L * (attempt + 1))
                    } catch (interrupted: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw interrupted
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("來源請求失敗")
    }

    private fun fetchFeed(category:String,feedUrl:String):List<NewsItem> {
        val sourceUrl = URL(feedUrl)
        val hostKey = sourceUrl.host.lowercase(Locale.ROOT)
        val hostPermit = hostPermits.computeIfAbsent(hostKey) { Semaphore(MAX_REQUESTS_PER_HOST) }
        hostPermit.acquire()
        var connection: HttpURLConnection? = null
        try {
            connection = sourceUrl.openConnection() as HttpURLConnection
            connection.requestMethod="GET"; connection.connectTimeout=12000; connection.readTimeout=15000
            connection.instanceFollowRedirects=true
            connection.setRequestProperty("User-Agent","ATLAS-OSINT/0.46.0 (RSS reader)")
            connection.setRequestProperty("Accept","application/rss+xml, application/xml, text/xml, */*")
            val code=connection.responseCode
            if(code !in 200..299) throw IllegalStateException("HTTP "+code)
            connection.inputStream.use { rawInput ->
                val input = BufferedInputStream(rawInput, 32 * 1024)
                val parser=Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,false)
                parser.setInput(input,null)
                val output=mutableListOf<NewsItem>()
                var inside=false
                var title=""; var summary=""; var link=""; var guid=""; var pubDate=""
                while(parser.next()!=XmlPullParser.END_DOCUMENT) {
                    when(parser.eventType) {
                        XmlPullParser.START_TAG -> {
                            if(parser.name.equals("item",true) || parser.name.equals("entry",true)) {
                                inside=true; title=""; summary=""; link=""; guid=""; pubDate=""
                            } else if(inside) {
                                when(parser.name.lowercase(Locale.ROOT)) {
                                    "title" -> title=parser.nextText().trim()
                                    "description","summary","content" -> summary=readElementText(parser).trim()
                                    "link" -> {
                                        val href=parser.getAttributeValue(null,"href")
                                        link=(href ?: parser.nextText()).trim()
                                    }
                                    "guid","id" -> guid=parser.nextText().trim()
                                    "pubdate","published","updated","date" -> pubDate=parser.nextText().trim()
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> if(inside && (parser.name.equals("item",true) || parser.name.equals("entry",true))) {
                            if(title.isNotBlank() && link.startsWith("http"))
                                output.add(NewsItem(title,cleanText(summary),link,parseDate(pubDate),category,guid.ifBlank { link },when (category) { "English · Reuters" -> "Reuters"; "English · AP" -> "Associated Press"; "简体中文 · 新华网" -> "新华网"; "Español · Agencia EFE" -> "Agencia EFE"; else -> "中央通訊社" }))
                            inside=false
                        }
                    }
                }
                return output
            }
        } finally {
            connection?.disconnect()
            hostPermit.release()
        }
    }


    private fun readElementText(parser: XmlPullParser): String {
        val text = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> text.append(parser.text)
            }
        }
        return text.toString()
    }

    private fun cleanText(value:String)=value.replace(Regex("<[^>]*>")," ").replace("&nbsp;"," ").replace(Regex("\\s+")," ").trim().take(700)
    private fun parseDate(value:String):Long {
        if(value.isBlank()) return 0L
        val formats=listOf("EEE, dd MMM yyyy HH:mm:ss Z","EEE, dd MMM yyyy HH:mm Z","yyyy-MM-dd'T'HH:mm:ssXXX","yyyy-MM-dd'T'HH:mm:ss'Z'")
        for(pattern in formats) try {
            val format=SimpleDateFormat(pattern,Locale.US); format.timeZone=TimeZone.getTimeZone("GMT")
            return format.parse(value)?.time ?: 0L
        } catch(_:Exception) { }
        return 0L
    }

    private fun renderArticles() {
        list.removeAllViews()
        val sorted=articles.values.sortedByDescending { it.published }
        if(sorted.isEmpty()) {
            list.addView(TextView(this).apply { text="目前沒有已保存報導。刷新後，成功取得的 RSS 條目會按發布時間排列。"; textSize=14f; setPadding(4,18,4,18) })
            return
        }
        sorted.take(250).forEach { item ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(14,12,14,12); setBackgroundColor(0xFFFFFFFF.toInt()) }
            card.addView(TextView(this).apply { text=when(item.publisher) { "Reuters" -> "Reuters · English"; "Associated Press" -> "Associated Press · English"; "新华网" -> "新华网 · 简体中文"; "Agencia EFE" -> "Agencia EFE · Español"; else -> item.category+ " · 中央通訊社" }; textSize=11f; setTextColor(0xFF667085.toInt()) })
            card.addView(TextView(this).apply { text=item.title; textSize=16f; setTypeface(null,Typeface.BOLD); setTextColor(0xFF172033.toInt()); setPadding(0,6,0,4) })
            if(item.summary.isNotBlank()) card.addView(TextView(this).apply { text=item.summary; textSize=13f; setTextColor(0xFF475467.toInt()) })
            card.addView(TextView(this).apply {
                text=if(item.published>0) SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date(item.published)) else "發布時間未提供"
                textSize=11f; setTextColor(0xFF8792A2.toInt()); setPadding(0,7,0,0)
            })
            card.setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(item.link))) }
            list.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=10 })
        }
    }

    private fun persist() {
        val array=JSONArray()
        articles.values.forEach { item -> array.put(JSONObject().apply {
            put("title",item.title); put("summary",item.summary); put("link",item.link)
            put("published",item.published); put("category",item.category); put("guid",item.guid); put("publisher",item.publisher)
        }) }
        getSharedPreferences("cna_news",MODE_PRIVATE).edit().putString("items",array.toString()).apply()
    }

    private fun loadSaved() {
        val raw=getSharedPreferences("cna_news",MODE_PRIVATE).getString("items",null) ?: return
        try {
            val array=JSONArray(raw)
            for(i in 0 until array.length()) {
                val obj=array.getJSONObject(i)
                val item=NewsItem(obj.optString("title"),obj.optString("summary"),obj.optString("link"),obj.optLong("published"),obj.optString("category"),obj.optString("guid"),obj.optString("publisher","中央通訊社"))
                articles[if(item.guid.isNotBlank()) item.guid else item.link]=item
            }
        } catch(_:Exception) { }
    }

    override fun onDestroy() { super.onDestroy(); executor.shutdownNow() }
}
