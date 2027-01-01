package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private data class Feed(val name:String,val domain:String,val url:String,val kind:String="rss",val note:String="")
private data class Item(val title:String,val source:String,val domain:String,val url:String,val time:Long,val detail:String="")

class MainActivity:Activity(){
 private val pool=Executors.newFixedThreadPool(12)
 private val ui=Handler(Looper.getMainLooper())
 private val data=LinkedHashMap<String,Item>()
 private lateinit var root:LinearLayout
 private lateinit var status:TextView
 private lateinit var list:LinearLayout
 private lateinit var refresh:Button
 private var busy=false
 private val feeds by lazy { makeFeeds() }
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun g(q:String)="https://news.google.com/rss/search?q="+enc(q)+"&hl=zh-TW&gl=TW&ceid=TW:zh-Hant"
 private fun makeFeeds()=listOf(
  Feed("台湾国防部 PLA 活动通报","军事与安全",g("site:mnd.gov.tw/en/news/plaact OR site:mnd.gov.tw/news/plaactlist")),
  Feed("中国国防部","军事与安全",g("site:mod.gov.cn 台湾 OR 台海 军事")),
  Feed("美国国防部","军事与安全",g("site:war.gov Taiwan Strait OR Taiwan")),
  Feed("美国印太司令部","军事与安全",g("site:pacom.mil Taiwan Strait OR Taiwan")),
  Feed("日本防卫省","军事与安全",g("site:mod.go.jp Taiwan Strait OR Taiwan")),
  Feed("菲律宾国防部","军事与安全",g("site:dnd.gov.ph Taiwan Strait OR Taiwan")),
  Feed("中央社 CNA 两岸","新闻与媒体","https://feeds.feedburner.com/rsscna/mainland"),
  Feed("中央社 CNA 国际","新闻与媒体","https://feeds.feedburner.com/rsscna/intworld"),
  Feed("Reuters","新闻与媒体",g("site:reuters.com Taiwan Strait OR Taiwan China")),
  Feed("Associated Press","新闻与媒体",g("site:apnews.com Taiwan Strait OR Taiwan China")),
  Feed("BBC","新闻与媒体",g("site:bbc.com/news Taiwan Strait OR Taiwan China")),
  Feed("德国之声 DW 亚洲","新闻与媒体","https://rss.dw.com/rdf/rss-en-asia"),
  Feed("台湾外交部","政府与外交",g("site:mofa.gov.tw Taiwan Strait")),
  Feed("中国外交部","政府与外交",g("site:fmprc.gov.cn Taiwan Strait OR Taiwan")),
  Feed("美国国务院","政府与外交",g("site:state.gov Taiwan Strait")),
  Feed("日本外务省","政府与外交",g("site:mofa.go.jp Taiwan Strait OR Taiwan")),
  Feed("菲律宾外交部","政府与外交",g("site:dfa.gov.ph Taiwan Strait OR Taiwan")),
  Feed("台湾海巡署","海上活动",g("site:cga.gov.tw 台湾 海巡")),
  Feed("日本海上保安厅","海上活动",g("site:kaiho.mlit.go.jp Taiwan OR East China Sea")),
  Feed("Taiwan Security Monitor","研究与OSINT",g("site:tsm.schar.gmu.edu Taiwan Strait")),
  Feed("中山大学 Taiwan Strait Monitor","研究与OSINT",g("site:ips.nsysu.edu.tw/en/explore/strait")),
  Feed("CSIS ChinaPower","研究与OSINT",g("site:chinapower.csis.org Taiwan Strait")),
  Feed("ADS-B.lol 实时航空位置","航空活动","https://api.adsb.lol/v2/lat/24.0/lon/121.0/dist/250","adsb"),
  Feed("OpenSky Network 航空状态","航空活动","https://opensky-network.org/api/states/all?lamin=20&lomin=115&lamax=28&lomax=125","opensky","覆盖取决于接收站；军机可能不可见"),
  Feed("OONI 台湾网络测量","网络空间","https://api.ooni.io/api/v1/measurements?probe_cc=TW&limit=20","json"),
  Feed("RIPE Atlas 台湾公开测量","网络空间","https://atlas.ripe.net/api/v2/measurements/?country=TW&status=2&limit=20","json"),
  Feed("OpenStreetMap Overpass 地理接口","地图与地理空间","https://overpass-api.de/api/interpreter?data="+enc("[out:json][timeout:20];node(24,119,26,123);out count;"),"json"),
  Feed("台湾周边海况与海浪 Open-Meteo","气象与海洋环境","https://marine-api.open-meteo.com/v1/marine?latitude=24&longitude=121&hourly=wave_height,wave_direction,wave_period&forecast_days=3","json"),
  Feed("USGS 台湾周边地震事件","地震与自然灾害","https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&minlatitude=20&maxlatitude=28&minlongitude=115&maxlongitude=130&orderby=time","json"),
  Feed("台湾海关与贸易动态","经济与供应链",g("site:customs.gov.tw 台湾 海关 贸易")),
  Feed("台湾港口与航运物流","经济与供应链",g("Taiwan port shipping logistics trade")),
  Feed("海底电缆状态公开资料","网络与关键基础设施","https://submarinecablestatus.com/data-and-sources","reference","公开资料与状态地图；部分实时状态来自第三方"),
  Feed("NASA FIRMS 卫星热点","卫星与遥感","https://firms.modaps.eosdis.nasa.gov/","locked","需要免费 MAP_KEY 才能调用数据 API"),
  Feed("Copernicus Sentinel 卫星影像","卫星与遥感","https://dataspace.copernicus.eu/","locked","影像检索/下载需要注册及认证"),
  Feed("GEBCO 海底地形数据","地图与地理空间","https://www.gebco.net/data_and_products/gridded_bathymetry_data/","reference","公开下载型地理数据，不是实时事件流"),
  Feed("AIS 船舶动态","海上活动","https://aisstream.io/","locked","需要 API key；商业 AIS 覆盖受供应商授权限制"),
  Feed("Cloudflare Radar","网络空间","https://radar.cloudflare.com/","locked","API 需要 Cloudflare API Token")
 )
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=0xFF202A36.toInt();window.navigationBarColor=0xFF202A36.toInt();home()}
 private fun base()=LinearLayout(this).apply{orientation=1;setPadding(dp(14),dp(10),dp(14),dp(10));setBackgroundColor(0xFFF3F6F9.toInt())}
 private fun txt(s:String,size:Float=13f,bold:Boolean=false,color:Int=0xFF243447.toInt())=TextView(this).apply{text=s;textSize=size;setTextColor(color);if(bold)setTypeface(null,android.graphics.Typeface.BOLD);setPadding(dp(3),dp(5),dp(3),dp(5))}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun home(){root=base();root.addView(txt("ATLAS OSINT",23f,true));root.addView(txt("研究目标",12f,false,0xFF738195.toInt()));root.addView(txt("台海局势  ›",21f,true,0xFF145A86.toInt()).apply{setPadding(dp(16),dp(18),dp(16),dp(18));setBackgroundColor(-1);setOnClickListener{target()}});root.addView(txt("点击目标进入专题页面。系统按目标配置各领域公开数据来源。"));setContentView(root)}
 private fun target(){
  root=base()
  val bar=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL}
  bar.addView(txt("‹  台海局势",21f,true).apply{setOnClickListener{home()}},LinearLayout.LayoutParams(0,dp(48),1f))
  refresh=Button(this).apply{text="手动刷新";isAllCaps=false;setOnClickListener{refreshAll()}}
  bar.addView(refresh);root.addView(bar)
  status=txt("打开页面自动刷新。");root.addView(status)
  root.addView(txt("已配置的信息领域",15f,true))
  feeds.groupBy{it.domain}.forEach{(d,fs)->root.addView(txt(d+" · "+fs.count{it.kind!="locked"&&it.kind!="reference"}+" 个可直接采集 · "+fs.count{it.kind=="locked"||it.kind=="reference"}+" 个需密钥/下载/交互",12f))}
  root.addView(txt("统一时间线（最新在前）",16f,true))
  val sc=ScrollView(this);list=LinearLayout(this).apply{orientation=1};sc.addView(list);root.addView(sc,LinearLayout.LayoutParams(-1,0,1f));setContentView(root);render();refreshAll()
 }
 private fun refreshAll(){
  if(busy)return
  busy=true
  val active=feeds.filter{it.kind=="rss"||it.kind=="adsb"||it.kind=="opensky"||it.kind=="json"}
  val done=AtomicInteger(0);refresh.isEnabled=false;refresh.text="刷新中…";status.text="正在并行刷新 "+active.size+" 个公开接口…"
  active.forEach{f->pool.execute{
   try{val found=when(f.kind){"rss"->rss(f);"adsb"->adsb(f);"opensky"->opensky(f);else->jsonFeed(f)}
    synchronized(data){found.forEach{v->val k=if(v.url.isNotBlank())v.url+v.title else v.title;if(!data.containsKey(k))data[k]=v}}
   }catch(_:Exception){}
   val n=done.incrementAndGet()
   ui.post{if(!isFinishing){status.text="刷新进度 "+n+"/"+active.size+" · 已汇总 "+data.size+" 条";render();if(n==active.size)finishRefresh()}}
  }}
 }
 private fun finishRefresh(){busy=false;refresh.isEnabled=true;refresh.text="手动刷新";status.text="刷新完成 · "+data.size+" 条 · 需密钥/下载/交互的来源已单独标明"}
 private fun connection(url:String)=(URL(url).openConnection() as HttpURLConnection).apply{requestMethod="GET";connectTimeout=7000;readTimeout=10000;useCaches=false;setRequestProperty("User-Agent","ATLAS-OSINT/0.48 Android");setRequestProperty("Accept","application/rss+xml, application/atom+xml, application/xml, application/json, */*")}
 private fun rss(f:Feed):List<Item>{
  val c=connection(f.url);try{if(c.responseCode !in 200..299)return emptyList()
   val p=XmlPullParserFactory.newInstance().newPullParser();p.setInput(c.inputStream,null);val out=mutableListOf<Item>();var e=p.eventType
   while(e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT){
    if(e==org.xmlpull.v1.XmlPullParser.START_TAG&&(p.name.equals("item",true)||p.name.equals("entry",true))){
     val tag=p.name;var title="";var link="";var date="";var desc="";var x=p.next()
     while(!(x==org.xmlpull.v1.XmlPullParser.END_TAG&&p.name.equals(tag,true))){
      if(x==org.xmlpull.v1.XmlPullParser.START_TAG)when(p.name.substringAfter(':').lowercase(Locale.ROOT)){
       "title"->title=p.nextText().trim()
       "link"->{val h=p.getAttributeValue(null,"href");if(!h.isNullOrBlank()){link=h;if(p.next()==org.xmlpull.v1.XmlPullParser.TEXT)p.next()}else link=p.nextText().trim()}
       "pubdate","published","updated","date"->date=p.nextText().trim()
       "description","summary"->if(desc.isBlank())desc=p.nextText().trim()
      }
      x=p.next();if(x==org.xmlpull.v1.XmlPullParser.END_DOCUMENT)break
     }
     if(title.isNotBlank())out.add(Item(title,f.name,f.domain,link,parseDate(date),desc))
    };e=p.next()
   };return out
  }finally{c.disconnect()}
 }
 private fun adsb(f:Feed):List<Item>{
  val c=connection(f.url);try{if(c.responseCode !in 200..299)return emptyList();val j=JSONObject(c.inputStream.bufferedReader().use{it.readText()});val a=j.optJSONArray("ac")?:return emptyList();val out=mutableListOf<Item>();val now=System.currentTimeMillis()
   for(i in 0 until a.length()){val v=a.optJSONObject(i)?:continue;val lat=v.optDouble("lat",Double.NaN);val lon=v.optDouble("lon",Double.NaN);if(lat.isNaN()||lon.isNaN())continue;val call=v.optString("flight").trim().ifBlank{v.optString("hex")};val detail="位置 "+lat+", "+lon+" · 高度 "+v.optString("alt_baro")+" ft · 速度 "+v.optString("gs")+" kt";out.add(Item("ADS-B 航空器 "+call,f.name,f.domain,f.url,now,detail))}
   return out
  }finally{c.disconnect()}
 }
 private fun opensky(f:Feed):List<Item>{
  val c=connection(f.url);try{if(c.responseCode !in 200..299)return emptyList();val j=JSONObject(c.inputStream.bufferedReader().use{it.readText()});val a=j.optJSONArray("states")?:return emptyList();val out=mutableListOf<Item>();val now=System.currentTimeMillis()
   for(i in 0 until a.length()){val v=a.optJSONArray(i)?:continue;val lat=v.optDouble(6,Double.NaN);val lon=v.optDouble(5,Double.NaN);if(lat.isNaN()||lon.isNaN())continue;out.add(Item("OpenSky 航空器 "+v.optString(1).trim(),f.name,f.domain,f.url,now,"位置 "+lat+", "+lon+" · 高度 "+v.optString(7)+" m"))};return out
  }finally{c.disconnect()}
 }
 private fun jsonFeed(f:Feed):List<Item>{
  val c=connection(f.url);try{if(c.responseCode !in 200..299)return emptyList();val body=c.inputStream.bufferedReader().use{it.readText()};return listOf(Item(f.name+"：公开接口响应",f.name,f.domain,f.url,System.currentTimeMillis(),body.take(400)))}finally{c.disconnect()}
 }
 private fun parseDate(s:String):Long{if(s.isBlank())return 0;val patterns=listOf("EEE, dd MMM yyyy HH:mm:ss zzz","EEE, dd MMM yyyy HH:mm:ss Z","yyyy-MM-dd'T'HH:mm:ssXXX","yyyy-MM-dd'T'HH:mm:ss'Z'","yyyy-MM-dd HH:mm:ss");for(p in patterns)try{return SimpleDateFormat(p,Locale.US).apply{isLenient=true;timeZone=TimeZone.getTimeZone("GMT")}.parse(s)?.time?:0}catch(_:Exception){};return 0}
 private fun render(){if(!::list.isInitialized)return;list.removeAllViews();val rows=synchronized(data){data.values.sortedByDescending{it.time}.take(400)};if(rows.isEmpty())list.addView(txt("正在等待首次采集结果。"));rows.forEach{v->val card=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));setBackgroundColor(-1);setOnClickListener{if(v.url.startsWith("http"))try{startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(v.url)))}catch(_:Exception){}}};card.addView(txt(v.title,14f,true));card.addView(txt(v.domain+" · "+v.source,11f,false,0xFF356B91.toInt()));card.addView(txt(if(v.time>0)SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(Date(v.time)) else "来源未提供发布时间",10f,false,0xFF738195.toInt()));if(v.detail.isNotBlank())card.addView(txt(v.detail.take(400),11f));list.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(7)})}}
 override fun onDestroy(){pool.shutdownNow();super.onDestroy()}
}
