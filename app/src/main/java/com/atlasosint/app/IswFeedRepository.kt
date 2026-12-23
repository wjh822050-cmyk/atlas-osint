package com.atlasosint.app
import android.content.Context
import android.text.Html
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class IswItem(val id:String,val section:String,val title:String,val link:String,val description:String,val publishedAt:Long)
data class IswRefreshResult(val success:Boolean,val added:Int,val sourcesSucceeded:Int,val sourcesFailed:Int,val message:String)

object IswFeedRepository {
 private const val PREFS="isw_public_feed"
 private const val ITEMS="isw_items"
 private const val CURSORS="isw_archive_cursors"
 private const val BASE="https://understandingwar.org/wp-json/wp/v2"
 private const val PAGE_SIZE=100
 private data class Source(val key:String,val label:String,val endpoint:String)
 private val sources=listOf(
  Source("research","Research and analysis","posts"),
  Source("maps","Conflict maps and geospatial products","map"),
  Source("newsroom","Newsroom and media","newsroom"),
  Source("pages","Public project and reference pages","pages"),
  Source("people","Public ISW staff and contributor profiles","people")
 )
 private val lock=Any()

 fun readSaved(context:Context):List<IswItem> {
  val raw=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(ITEMS,"[]") ?: "[]"
  return runCatching {
   val a=JSONArray(raw)
   (0 until a.length()).mapNotNull { i ->
    val o=a.optJSONObject(i) ?: return@mapNotNull null
    IswItem(o.optString("id"),o.optString("section"),o.optString("title"),o.optString("link"),o.optString("description"),o.optLong("publishedAt"))
   }.sortedWith(compareByDescending<IswItem>{it.publishedAt>0L}.thenByDescending{it.publishedAt})
  }.getOrDefault(emptyList())
 }

 fun refresh(context:Context):IswRefreshResult = synchronized(lock) {
  val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
  val existing=readSaved(context)
  val merged=LinkedHashMap<String,IswItem>()
  existing.forEach { merged.putIfAbsent(it.id,it) }
  val cursors=runCatching { JSONObject(prefs.getString(CURSORS,"{}") ?: "{}") }.getOrDefault(JSONObject())
  val executor=Executors.newFixedThreadPool(4)
  val results=try {
   executor.invokeAll(sources.map { source ->
    Callable {
     val cursor=cursors.optInt(source.key,3)
     val found=mutableListOf<IswItem>()
     var okPages=0
     var nextCursor=cursor
     var hadFailure=false
     // Refresh newest pages and scan up to five older archive pages per run.
     val pages=listOf(1,2)+(if(cursor>=3) (cursor until cursor+5).toList() else emptyList())
     for(page in pages.distinct()) {
      try {
       val pageItems=fetchPage(source,page)
       okPages++
       found.addAll(pageItems)
       if(page>=3) {
        nextCursor=if(pageItems.size==PAGE_SIZE) page+1 else -1
        if(pageItems.size<PAGE_SIZE) break
       }
      } catch(_:Exception) {
       hadFailure=true
       if(page>=3) nextCursor=page
       break
      }
     }
     SourceResult(source,found.distinctBy{it.id},okPages,hadFailure,nextCursor)
    }
   }).map{it.get()}
  } finally { executor.shutdown() }

  var succeeded=0
  var failed=0
  val updated=JSONObject()
  results.forEach { r ->
   if(r.successfulPages>0) succeeded++ else failed++
   if(r.failed) failed++
   updated.put(r.source.key,r.nextCursor)
   r.items.forEach { merged.putIfAbsent(it.id,it) }
  }
  val sorted=merged.values.sortedWith(compareByDescending<IswItem>{it.publishedAt>0L}.thenByDescending{it.publishedAt})
  val array=JSONArray()
  sorted.forEach { item ->
   array.put(JSONObject().apply {
    put("id",item.id); put("section",item.section); put("title",item.title)
    put("link",item.link); put("description",item.description); put("publishedAt",item.publishedAt)
   })
  }
  prefs.edit().putString(ITEMS,array.toString()).putString(CURSORS,updated.toString()).apply()
  val added=sorted.count{item->existing.none{it.id==item.id}}
  val message=when {
   failed==0 -> "ISW 英文公开内容更新成功"
   succeeded>0 -> "ISW 部分栏目更新成功，历史目录继续分批归档"
   else -> "ISW 本次更新失败，已保留本地资料"
  }
  IswRefreshResult(succeeded>0,added,succeeded,failed,message)
 }

 private data class SourceResult(val source:Source,val items:List<IswItem>,val successfulPages:Int,val failed:Boolean,val nextCursor:Int)

 private fun fetchPage(source:Source,page:Int):List<IswItem> {
  val url=URL("$BASE/${source.endpoint}?per_page=$PAGE_SIZE&page=$page&_fields=id,date_gmt,modified_gmt,link,title,excerpt")
  val c=(url.openConnection() as HttpURLConnection).apply {
   requestMethod="GET"; connectTimeout=10000; readTimeout=18000; instanceFollowRedirects=true
   setRequestProperty("User-Agent","ATLAS-OSINT-Android/1.0")
   setRequestProperty("Accept","application/json")
  }
  try {
   val code=c.responseCode
   if(code == 400 && page >= 3) return emptyList()
   if(code !in 200..299) throw IllegalStateException("HTTP $code")
   val body=c.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}
   val a=JSONArray(body)
   return (0 until a.length()).mapNotNull { i ->
    val o=a.optJSONObject(i) ?: return@mapNotNull null
    val link=o.optString("link").trim()
    if(!link.startsWith("https://understandingwar.org/")) return@mapNotNull null
    val title=renderedText(o.optJSONObject("title")?.optString("rendered").orEmpty())
    if(title.isBlank()) return@mapNotNull null
    val excerpt=renderedText(o.optJSONObject("excerpt")?.optString("rendered").orEmpty())
    val date=o.optString("date_gmt").ifBlank{o.optString("modified_gmt")}
    IswItem("${source.key}:${o.optLong("id")}",source.label,title,link,excerpt.take(1200),parseDate(date))
   }
  } finally { c.disconnect() }
 }

 private fun renderedText(value:String):String =
  Html.fromHtml(value,Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+")," ").trim()

 private fun parseDate(value:String):Long {
  if(value.isBlank()) return 0L
  return try { Instant.parse(if(value.endsWith("Z")) value else "${value}Z").toEpochMilli() }
  catch(_:DateTimeParseException){0L}
 }
}