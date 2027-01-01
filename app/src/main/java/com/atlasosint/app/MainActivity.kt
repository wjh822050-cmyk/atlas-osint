package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

private data class NewsFeed(val name: String, val url: String)

private const val JIMU_API_URL = "https://yth.ctdsb.net/amc/client/listContentByColumn"

private val NEWS_FEEDS = listOf(
    NewsFeed("极目新闻（官网实时新闻列表）", JIMU_API_URL),
    NewsFeed("中央社 CNA（政治，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/politics"),
    NewsFeed("中央社 CNA（國際，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/intworld"),
    NewsFeed("中央社 CNA（兩岸，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/mainland"),
    NewsFeed("中央社 CNA（財經，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/finance"),
    NewsFeed("中央社 CNA（科技，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/technology"),
    NewsFeed("中央社 CNA（生活，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/lifehealth"),
    NewsFeed("中央社 CNA（社會，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/social"),
    NewsFeed("中央社 CNA（地方，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/local"),
    NewsFeed("中央社 CNA（文化，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/culture"),
    NewsFeed("中央社 CNA（運動，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/sport"),
    NewsFeed("中央社 CNA（娛樂，官方繁體中文 RSS）", "https://feeds.feedburner.com/rsscna/stars"),
    NewsFeed("BBC News（Top Stories）", "https://feeds.bbci.co.uk/news/rss.xml"),
    NewsFeed("BBC World Service（Global News Podcast，官方 RSS）", "https://podcasts.files.bbci.co.uk/p02nq0gn.rss"),
    NewsFeed("BBC News（World）", "https://feeds.bbci.co.uk/news/world/rss.xml"),
    NewsFeed("BBC News（Asia）", "https://feeds.bbci.co.uk/news/world/asia/rss.xml"),
    NewsFeed("BBC News（China）", "https://feeds.bbci.co.uk/news/world/asia/china/rss.xml"),
    NewsFeed("BBC News（Europe）", "https://feeds.bbci.co.uk/news/world/europe/rss.xml"),
    NewsFeed("BBC News（Middle East）", "https://feeds.bbci.co.uk/news/world/middle_east/rss.xml"),
    NewsFeed("BBC News（US & Canada）", "https://feeds.bbci.co.uk/news/world/us_and_canada/rss.xml"),
    NewsFeed("BBC News（Africa）", "https://feeds.bbci.co.uk/news/world/africa/rss.xml"),
    NewsFeed("BBC News（UK）", "https://feeds.bbci.co.uk/news/uk/rss.xml"),
    NewsFeed("BBC News（Politics）", "https://feeds.bbci.co.uk/news/politics/rss.xml"),
    NewsFeed("BBC News（Business）", "https://feeds.bbci.co.uk/news/business/rss.xml"),
    NewsFeed("BBC News（Technology）", "https://feeds.bbci.co.uk/news/technology/rss.xml"),
    NewsFeed("BBC News（Science & Environment）", "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml"),
    NewsFeed("BBC News（Health）", "https://feeds.bbci.co.uk/news/health/rss.xml"),
    NewsFeed("BBC News（Entertainment & Arts）", "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml"),
    NewsFeed("以色列时报 The Times of Israel（全部新闻）", "https://www.timesofisrael.com/feed/"),
    NewsFeed("以色列时报（以色列与地区）", "https://www.timesofisrael.com/israel-and-the-region/feed/"),
    NewsFeed("以色列时报（突发与实时报道）", "https://www.timesofisrael.com/feed/?post_type=liveblog_entry"),
    NewsFeed("观察者网（头条）", "https://rsshub.app/guancha/headline"),
    NewsFeed("Sky News（综合新闻）", "https://feeds.skynews.com/feeds/rss/home.xml"),
    NewsFeed("Sky News（英国新闻）", "https://feeds.skynews.com/feeds/rss/uk.xml"),
    NewsFeed("Sky News（国际新闻）", "https://feeds.skynews.com/feeds/rss/world.xml"),
    NewsFeed("Sky News（美国新闻）", "https://feeds.skynews.com/feeds/rss/us.xml"),
    NewsFeed("Sky News（商业财经）", "https://feeds.skynews.com/feeds/rss/business.xml"),
    NewsFeed("Sky News（政治新闻）", "https://feeds.skynews.com/feeds/rss/politics.xml"),
    NewsFeed("Sky News（科技新闻）", "https://feeds.skynews.com/feeds/rss/technology.xml"),
    NewsFeed("Sky News（娱乐新闻）", "https://feeds.skynews.com/feeds/rss/entertainment.xml"),
    NewsFeed("Sky News（奇闻新闻）", "https://feeds.skynews.com/feeds/rss/strange.xml"),
    NewsFeed("CNN", "https://news.google.com/rss/search?q=when:24h+site:cnn.com+-intitle:sitemap+-site:cnn.com/business/calculators&hl=en-US&gl=US&ceid=US:en"),
    NewsFeed("ITV News（英国与国际新闻，网站限定 RSS）", "https://news.google.com/rss/search?q=site%3Aitv.com%2Fnews+when%3A7d&hl=en-GB&gl=GB&ceid=GB%3Aen"),
    NewsFeed("Channel 4 News（官方 RSS）", "https://www.channel4.com/news/feed"),
    NewsFeed("Reuters (Google News)", "https://news.google.com/rss/search?q=site%3Areuters.com+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("大陆委员会（官方新闻）", "https://www.mac.gov.tw/OpenData.aspx?SN=FB01D469347C76A7"),
    NewsFeed("聚焦中国（官方 RSS）", "https://chinafocus.news/rss.xml"),
    NewsFeed("The Straits Times（Singapore）", "https://www.straitstimes.com/news/singapore/rss.xml"),
    NewsFeed("The Straits Times（Asia）", "https://www.straitstimes.com/news/asia/rss.xml"),
    NewsFeed("The Straits Times（World）", "https://www.straitstimes.com/news/world/rss.xml"),
    NewsFeed("The Straits Times（Opinion）", "https://www.straitstimes.com/news/opinion/rss.xml"),
    NewsFeed("The Straits Times（Life）", "https://www.straitstimes.com/news/life/rss.xml"),
    NewsFeed("The Straits Times（Business）", "https://www.straitstimes.com/news/business/rss.xml"),
    NewsFeed("The Straits Times（Sport）", "https://www.straitstimes.com/news/sport/rss.xml"),
    NewsFeed("The Straits Times（Tech）", "https://www.straitstimes.com/news/tech/rss.xml"),
    NewsFeed("The Straits Times（Multimedia）", "https://www.straitstimes.com/news/multimedia/rss.xml"),
    NewsFeed("The Straits Times（Newsletter）", "https://www.straitstimes.com/news/newsletter/rss.xml"),
    NewsFeed("联合早报（中港台即时）", "https://rsshub.app/zaobao/realtime/china"),
    NewsFeed("联合早报（国际即时）", "https://rsshub.app/zaobao/realtime/world"),
    NewsFeed("联合早报（财经即时）", "https://rsshub.app/zaobao/realtime/zfinance"),
    NewsFeed("联合早报（东南亚新闻）", "https://rsshub.app/zaobao/znews/sea"),
    NewsFeed("德国之声 DW（中文全部新闻）", "https://rss.dw.com/rdf/rss-chi-all"),
    NewsFeed("DW（English Top Stories）", "https://rss.dw.com/rdf/rss-en-top"),
    NewsFeed("DW（English World）", "https://rss.dw.com/rdf/rss-en-world"),
    NewsFeed("DW（English Asia）", "https://rss.dw.com/rdf/rss-en-asia"),
    NewsFeed("新华社新闻（新华网，RSSHub 生成）", "https://plink.anyfeeder.com/newscn/whxw"),
    NewsFeed("自由亚洲电台（普通话，官方 RSS）", "https://www.rfa.org/arc/outboundfeeds/mandarin/rss/"),
    NewsFeed("美国之音中文（官方 RSS）", "https://www.voachinese.com/api/zm_yql-vomx-tpeybti"),
    NewsFeed("首都之窗（Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Abeijing.gov.cn%2Fywdt%2Fyaowen+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("RFI 法广（中文，官方 RSS）", "https://www.rfi.fr/cn/rss"),
    NewsFeed("France Télévisions旗下 franceinfo（综合新闻，官方 RSS）", "https://www.franceinfo.fr/titres.rss"),
    NewsFeed("RFI（English，官方 RSS）", "https://www.rfi.fr/en/rss"),
    NewsFeed("联合国新闻 UN News（中文全部新闻，官方 RSS）", "https://news.un.org/feed/subscribe/zh/news/all/rss.xml"),
    NewsFeed("联合国新闻 UN News（English All News，官方 RSS）", "https://news.un.org/feed/subscribe/en/news/all/rss.xml"),
    NewsFeed("联合国新闻 ONU Info（Français，官方 RSS）", "https://news.un.org/feed/subscribe/fr/news/all/rss.xml"),
    NewsFeed("联合国新闻 Noticias ONU（Español，官方 RSS）", "https://news.un.org/feed/subscribe/es/news/all/rss.xml"),
    NewsFeed("联合国新闻 أخبار الأمم المتحدة（العربية，官方 RSS）", "https://news.un.org/feed/subscribe/ar/news/all/rss.xml"),
    NewsFeed("联合国新闻 Новости ООН（Русский，官方 RSS）", "https://news.un.org/feed/subscribe/ru/news/all/rss.xml"),
    NewsFeed("GDELT DOC 2.0（全球新闻检索，近 24 小时）", "https://api.gdeltproject.org/api/v2/doc/doc?query=(war%20OR%20conflict%20OR%20military%20OR%20politics%20OR%20election%20OR%20diplomacy%20OR%20sanctions%20OR%20protest%20OR%20crisis%20OR%20attack%20OR%20strike%20OR%20Taiwan%20OR%20Ukraine%20OR%20Russia%20OR%20China%20OR%20Israel%20OR%20Iran)&mode=ArtList&format=rss&maxrecords=75&timespan=1d&sort=DateDesc"),
    NewsFeed("自由时报（全部新闻，官方 RSS）", "https://news.ltn.com.tw/rss/all.xml"),
    NewsFeed("自由追新闻（自由时报官方 YouTube 视频新闻，Atom）", "https://www.youtube.com/feeds/videos.xml?channel_id=UCXN1qQ7whGVP5JbgqS-4x_A"),
    NewsFeed("海湾新闻 Gulf News（官方 RSS）", "https://gulfnews.com/feed"),
    NewsFeed("中国政府网（最新政策，RSSHub）", "https://rsshub.app/gov/zhengce/zuixin"),
    NewsFeed("中国国防部（官方站点内容，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amod.gov.cn%2Fgfbw%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("央广军事（央广网军事频道，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amilitary.cnr.cn%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国司法部（官方站点新闻，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amoj.gov.cn%2Fpub%2Fsfbgw%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国教育部（官方新闻，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amoe.gov.cn%2Fjyb_xwfb%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国教育部（政府信息公开，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amoe.gov.cn%2Fjyb_xxgk%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国教育部（政策文件，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amoe.gov.cn%2Fsrcsite%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("美国司法部（官方新闻稿，justice.gov）", "https://news.google.com/rss/search?q=site%3Ajustice.gov%2Fopa%2Fpr+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("美国国防部（官方新闻）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?max=10&ContentType=1&Site=945"),
    NewsFeed("美国国防部（官方公告）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=2&Site=945&max=10"),
    NewsFeed("美国国防部（官方新闻稿）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=9&Site=945&max=10"),
    NewsFeed("美国国防部（官方演讲）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=11&Site=945&max=10"),
    NewsFeed("美国国防部（官方文字记录）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=13&Site=945&max=10"),
    NewsFeed("美国国防部（合同公告）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=400&Site=945&max=10"),
    NewsFeed("美国国防部（专题报道）", "https://www.war.gov/DesktopModules/ArticleCS/RSS.ashx?ContentType=800&Site=945&max=10"),
    NewsFeed("美国国防部（官方照片）", "https://www.war.gov/desktopmodules/imagegallery/dgovfeeds/leadphotos.ashx?SMPI=1096&ModuleId=579&TabId=131"),
    NewsFeed("ISW（战争研究所，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Aunderstandingwar.org%2Fresearch+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("GFW Report（官方 RSS）", "https://gfw.report/index.xml"),
    NewsFeed("国际特赦组织 Amnesty International（全球英文官方 RSS）", "https://www.amnesty.org/en/feed/?contentType=2564"),
    NewsFeed("腾讯新闻（综合新闻，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Anews.qq.com%2Frain%2Fa%2F&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("Liveuamap（全球冲突与安全事件，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Aliveuamap.com%2Fen%2F+OR+site%3Aliveuamap.com%2F2026%2F&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("新京报（Google News RSS 聚合，来源限定 bjnews.com.cn）", "https://news.google.com/rss/search?q=site%3Abjnews.com.cn%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("Bellingcat（官方 RSS，调查报道与 OSINT）", "https://www.bellingcat.com/feed/"),
    NewsFeed("克里姆林宫（俄罗斯总统府，官方 Atom 全部动态）", "https://kremlin.ru/events/all/feed"),
    NewsFeed("乌克兰总统府（官方英文 RSS）", "https://www.president.gov.ua/en/rss/news/last.rss"),
    NewsFeed("焦点 Focus（中文官方 RSS）", "https://focus-news.info/zh/rss"),
    NewsFeed("世界银行 World Bank Group（官方新闻与博客，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Aworldbank.org%2Fen%2Fnews+OR+site%3Aworldbank.org%2Fnews%2F+OR+site%3Ablogs.worldbank.org&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("界面新闻（全部新闻，官方 RSS）", "https://a.jiemian.com/index.php?m=article&a=rss"),
    NewsFeed("央视网 CCTV（新闻频道，RSSHub 转换源）", "https://rsshub.app/cctv/news"),

    NewsFeed("国是直通车（Google News RSS 聚合）", "https://news.google.com/rss/search?q=%22%E5%9B%BD%E6%98%AF%E7%9B%B4%E9%80%9A%E8%BD%A6%22&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国新闻社（中新网即时新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/scroll-news.xml"),
    NewsFeed("中国新闻社（国际新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/world.xml"),
    NewsFeed("中国新闻社（财经新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/finance.xml"),
    NewsFeed("澎湃新闻（要闻，全文 RSS）", "https://feed.quanwenrss.com/feed/thepaper-latest.xml"),
    NewsFeed("中国新闻网（要闻导读，官方 RSS）", "https://www.chinanews.com.cn/rss/importnews.xml"),
    NewsFeed("美国国务院（新闻稿）", "https://www.state.gov/rss-feed/press-releases/feed/"),
    NewsFeed("美国国务院（国务院发布汇总）", "https://www.state.gov/rss-feed/collected-department-releases/feed/"),
    NewsFeed("美国国务院（每日新闻发布会）", "https://www.state.gov/rss-feed/department-press-briefings/feed/"),
    NewsFeed("美国国务院（国务卿讲话）", "https://www.state.gov/rss-feed/secretarys-remarks/feed/"),
    NewsFeed("美国国务院（公开日程）", "https://www.state.gov/rss-feed/public-schedule/feed/"),
    NewsFeed("美国国务院（东亚与太平洋）", "https://www.state.gov/rss-feed/east-asia-and-the-pacific/feed/"),
    NewsFeed("美国国务院（欧洲与欧亚）", "https://www.state.gov/rss-feed/europe-and-eurasia/feed/"),
    NewsFeed("美国国务院（近东）", "https://www.state.gov/rss-feed/near-east/feed/"),
    NewsFeed("美国国务院（南亚与中亚）", "https://www.state.gov/rss-feed/south-and-central-asia/feed/"),
    NewsFeed("美国国务院（西半球）", "https://www.state.gov/rss-feed/western-hemisphere/feed/"),
    NewsFeed("美国国务院（非洲）", "https://www.state.gov/rss-feed/africa/feed/"),
    NewsFeed("美国国务院（国际组织）", "https://www.state.gov/rss-feed/international-organizations/feed/"),
    NewsFeed("美国国务院（外交安全）", "https://www.state.gov/rss-feed/diplomatic-security/feed/"),
    NewsFeed("美国国务院（国际条约与协定）", "https://www.state.gov/rss-feed/treaties-new/feed/"),
    NewsFeed("美国国务院（旅行警示）", "https://travel.state.gov/_res/rss/TAsTWs.xml"),
    NewsFeed("X：@whyyoutouzhele（李老师不是你老师）", "https://teapawt.org/whyyoutouzhele/rss"),
    NewsFeed("USGS 美国地质调查局（全球最近 1 小时地震，官方 Atom）", "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/all_hour.atom"),
    NewsFeed("USGS 美国地质调查局（全球最近 1 天地震，官方 Atom）", "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/all_day.atom"),
    NewsFeed("USGS 美国地质调查局（全球显著地震，最近 1 周，官方 Atom）", "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/significant_week.atom"),
    NewsFeed("印度时报 The Times of India（头条，官方 RSS）", "https://timesofindia.indiatimes.com/rssfeedstopstories.cms"),
    NewsFeed("印度时报 The Times of India（印度新闻，官方 RSS）", "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms"),
    NewsFeed("印度时报 The Times of India（国际新闻，官方 RSS）", "https://timesofindia.indiatimes.com/rssfeeds/296589292.cms"),
    NewsFeed("大纪元时报（中国大陆新闻，中文 RSS）", "https://feed.epochtimes.com/gb/nsc413.htm/feed"),
    NewsFeed("工商时报（全部新闻，官方繁體中文 RSS）", "https://www.ctee.com.tw/rss_web/livenews/ctee"),
    NewsFeed("中华网（国内新闻，RSSHub）", "https://rsshub.app/china/news/domestic"),
    NewsFeed("中华网（国际新闻，RSSHub）", "https://rsshub.app/china/news/international"),
    NewsFeed("中华网（社会新闻，RSSHub）", "https://rsshub.app/china/news/social"),
    NewsFeed("中华网（新闻100，RSSHub）", "https://rsshub.app/china/news/news100"),
    NewsFeed("紫牛新闻（Google 新闻 RSS，限定紫牛新闻官方站点）", "https://news.google.com/rss/search?q=site%3Awap.yzwb.net+OR+site%3Ayzwb.net+%22%E7%B4%AB%E7%89%9B%E6%96%B0%E9%97%BB%22&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("明慧网（官方 RSS，仅供海外读者）", "https://www.minghui.org/index.xml"),
    NewsFeed("上观新闻（Google 新闻 RSS，限定 shobserver.com）", "https://news.google.com/rss/search?q=site%3Ashobserver.com+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("纽约时报 The New York Times（首页，官方英文 RSS）", "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml"),
    NewsFeed("纽约时报 The New York Times（世界，官方英文 RSS）", "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"),
    NewsFeed("华盛顿邮报 The Washington Post（世界，官方 RSS）", "https://www.washingtonpost.com/arcio/rss/category/world/"),
    NewsFeed("华盛顿邮报 The Washington Post（美国政治，官方 RSS）", "https://www.washingtonpost.com/arcio/rss/category/politics/"),
    NewsFeed("华盛顿邮报 The Washington Post（美国国内，官方 RSS）", "https://www.washingtonpost.com/arcio/rss/category/national/"),
    NewsFeed("华尔街日报 The Wall Street Journal（世界，官方 RSS）", "https://feeds.content.dowjones.io/public/rss/RSSWorldNews"),
    NewsFeed("华尔街日报 The Wall Street Journal（美国，官方 RSS）", "https://feeds.content.dowjones.io/public/rss/RSSUSnews"),
    NewsFeed("华尔街日报 The Wall Street Journal（美国商业，官方 RSS）", "https://feeds.content.dowjones.io/public/rss/WSJcomUSBusiness"),
    NewsFeed("卢森堡 RTL Today（头条，官方 RSS）", "https://today.rtl.lu/rss/feed/headlines.rss"),
    NewsFeed("卢森堡 RTL Today（国际新闻，官方 RSS）", "https://today.rtl.lu/news/world.rss"),
    NewsFeed("卢森堡 RTL Today（卢森堡本地新闻，官方 RSS）", "https://today.rtl.lu/news/luxembourg.rss"),
    NewsFeed("看看新闻 Knews（近 7 天，Google 新闻 RSS 聚合，限定 kankanews.com）", "https://news.google.com/rss/search?q=site%3Akankanews.com+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"    NewsFeed("人口与社会统计 · Eurostat（人口与社会条件：统计新闻稿，官方 Atom）", "https://ec.europa.eu/eurostat/en/search?p_p_id=estatsearchportlet_WAR_estatsearchportlet&p_p_lifecycle=2&p_p_state=maximized&p_p_mode=view&p_p_resource_id=atom&_estatsearchportlet_WAR_estatsearchportlet_theme=PER_POPSOC&_estatsearchportlet_WAR_estatsearchportlet_collection=CAT_PREREL"),
    NewsFeed("人口与社会统计 · Eurostat（人口与社会条件：官方新闻）", "https://ec.europa.eu/eurostat/en/search?p_p_id=estatsearchportlet_WAR_estatsearchportlet&p_p_lifecycle=2&p_p_state=maximized&p_p_mode=view&p_p_resource_id=atom&_estatsearchportlet_WAR_estatsearchportlet_theme=PER_POPSOC&_estatsearchportlet_WAR_estatsearchportlet_collection=CAT_EURNEW"),
    NewsFeed("人口与社会统计 · Eurostat（人口与社会条件：数据集更新，官方 Atom）", "https://ec.europa.eu/eurostat/en/search?p_p_id=estatsearchportlet_WAR_estatsearchportlet&p_p_lifecycle=2&p_p_state=maximized&p_p_mode=view&p_p_resource_id=atom&_estatsearchportlet_WAR_estatsearchportlet_theme=PER_POPSOC&_estatsearchportlet_WAR_estatsearchportlet_collection=dataset"),
    NewsFeed("人口与社会统计 · 美国人口普查局（官方新闻稿）", "https://www.census.gov/content/census/en/newsroom/press-releases.xml"),
    NewsFeed("人口与社会统计 · 美国人口普查局（人口与社会研究 Research Matters）", "https://www.census.gov/content/census/en/newsroom/blogs/research-matters.xml"),
    NewsFeed("人口与社会统计 · 美国人口普查局（经济指标）", "https://www.census.gov/economic-indicators/indicator.xml"),
    NewsFeed("人口与社会统计 · 美国劳工统计局 BLS（最新统计数字，官方 RSS）", "https://www.bls.gov/feed/bls_latest.rss"),
    NewsFeed("人口与社会统计 · 中国国家统计局（人口、就业、教育、卫生、收入，官方站点检索）", "https://news.google.com/rss/search?q=site%3Astats.gov.cn+%28%E4%BA%BA%E5%8F%A3+OR+%E5%B0%B1%E4%B8%9A+OR+%E5%B1%85%E6%B0%91%E6%94%B6%E5%85%A5+OR+%E6%95%99%E8%82%B2+OR+%E5%8D%AB%E7%94%9F+OR+%E6%99%AE%E6%9F%A5%29+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("人口与社会统计 · 英国国家统计局 ONS（人口、社会与劳动力统计）", "https://news.google.com/rss/search?q=site%3Aons.gov.uk+%28population+OR+demography+OR+migration+OR+employment+OR+health+OR+education+OR+poverty%29+when%3A7d&hl=en-GB&gl=GB&ceid=GB%3Aen"),
    NewsFeed("人口与社会统计 · 加拿大统计局 Statistics Canada（人口与社会统计）", "https://news.google.com/rss/search?q=site%3Astatcan.gc.ca+%28population+OR+census+OR+migration+OR+labour+OR+health+OR+education%29+when%3A7d&hl=en-CA&gl=CA&ceid=CA%3Aen"),
    NewsFeed("人口与社会统计 · 联合国人口司与人口展望（UN DESA）", "https://news.google.com/rss/search?q=site%3Aun.org%2Fdevelopment%2Fdesa+%28population+OR+demographic+OR+migration+OR+fertility+OR+mortality%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("人口与社会统计 · 世界银行（人口、贫困、社会保护与发展数据）", "https://news.google.com/rss/search?q=site%3Aworldbank.org+%28population+OR+poverty+OR+social+protection+OR+inequality+OR+education+OR+health%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("人口与社会统计 · 国际劳工组织 ILO（就业、失业与劳动条件）", "https://news.google.com/rss/search?q=site%3Ailo.org+%28employment+OR+unemployment+OR+wages+OR+labour+statistics%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("人口与社会统计 · 世界卫生组织 WHO（人口健康与卫生统计）", "https://news.google.com/rss/search?q=site%3Awho.int+%28health+statistics+OR+mortality+OR+life+expectancy+OR+population+health%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
    NewsFeed("人口与社会统计 · 联合国教科文组织 UNESCO UIS（教育与文化统计）", "https://news.google.com/rss/search?q=site%3Auis.unesco.org+%28education+statistics+OR+literacy+OR+enrolment%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
),
)

private data class NewsItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val sourceNames: Set<String>
)

private data class FeedResult(
    val feed: NewsFeed,
    val items: List<NewsItem>,
    val error: String? = null
)

class MainActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newFixedThreadPool(12)
    private lateinit var statusView: TextView
    private lateinit var refreshButton: Button
    private lateinit var listContainer: LinearLayout
    private var refreshing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        buildScreen()
        refreshNews()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshNews() }
        }
        header.addView(refreshButton)
        root.addView(header)
        statusView = TextView(this).apply {
            text = "打开时自动刷新"
            textSize = 11f
            setTextColor(0xFF738195.toInt())
            setPadding(dp(2), 0, 0, dp(5))
        }
        root.addView(statusView)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun refreshNews() {
        if (refreshing || isFinishing) return
        refreshing = true
        refreshButton.isEnabled = false
        refreshButton.text = "刷新中…"
        statusView.text = "正在刷新时间线…"
        executor.execute {
            val results = executor.invokeAll(NEWS_FEEDS.map { feed ->
                Callable {
                    try {
                        FeedResult(feed, downloadAndParse(feed))
                    } catch (error: Exception) {
                        FeedResult(feed, emptyList(), error.message ?: error.javaClass.simpleName)
                    }
                }
            }).map { it.get() }

            val successful = results.filter { it.error == null }
            val merged = results.flatMap { it.items }
                .groupBy { normalizeLink(it.link) }
                .values
                .map { duplicates ->
                    val first = duplicates.first()
                    first.copy(sourceNames = duplicates.flatMap { it.sourceNames }.toSet())
                }
                .sortedByDescending { it.publishedAt }

            mainHandler.post {
                if (!isFinishing) {
                    renderItems(merged.take(250))
                    val failed = results.filter { it.error != null }
                    statusView.text = "更新于 ${clockNow()} · ${merged.size} 条"
                    if (failed.isNotEmpty()) {
                        statusView.text = "${statusView.text} · ${failed.size} 个来源暂不可用"
                    }
                }
                finishRefresh()
            }
        }
    }

    private fun finishRefresh() {
        refreshing = false
        refreshButton.isEnabled = true
        refreshButton.text = "手动刷新"
    }

    private fun downloadAndParse(feed: NewsFeed): List<NewsItem> {
        if (feed.url == JIMU_API_URL) return downloadJimuNews(feed.name)
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 8000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.46 Android RSS Reader")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val raw = BufferedInputStream(connection.inputStream)
            val stream: InputStream = if (
                connection.contentEncoding.equals("gzip", ignoreCase = true)
            ) GZIPInputStream(raw) else raw
            return stream.use { parseRss(it, feed.name) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRss(input: InputStream, sourceName: String): List<NewsItem> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(input, null)
        val results = mutableListOf<NewsItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                (parser.name.equals("item", true) || parser.name.equals("entry", true))) {
                val itemTag = parser.name
                var title = ""
                var link = ""
                var description = ""
                var pubDate = ""
                var itemEvent = parser.next()
                while (!(itemEvent == XmlPullParser.END_TAG && parser.name.equals(itemTag, true))) {
                    if (itemEvent == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                val rel = parser.getAttributeValue(null, "rel")
                                if (!href.isNullOrBlank() && (rel.isNullOrBlank() || rel == "alternate")) {
                                    link = href.trim()
                                    if (parser.next() == XmlPullParser.TEXT) parser.next()
                                } else {
                                    link = parser.nextText().trim()
                                }
                            }
                            "description", "summary", "content" -> {
                                val value = parser.nextText().trim()
                                if (description.isBlank()) description = value
                            }
                            "pubdate", "published", "updated", "date" -> {
                                val value = parser.nextText().trim()
                                if (pubDate.isBlank() || parser.name.equals("published", true)) pubDate = value
                            }
                        }
                    }
                    itemEvent = parser.next()
                    if (itemEvent == XmlPullParser.END_DOCUMENT) break
                }
                if (title.isNotBlank() && (link.startsWith("https://") || link.startsWith("http://"))) {
                    results.add(NewsItem(title, link, description, parseDate(pubDate), setOf(sourceName)))
                }
            }
            event = parser.next()
        }
        return results
    }


    private fun downloadJimuNews(sourceName: String): List<NewsItem> {
        val requestTime = System.currentTimeMillis()
        val firstHash = md5("hbrb-app-amc\$" + requestTime)
        val token = md5("h5Client-id\$" + firstHash + "\$" + requestTime)
        val body = "focusNo=5&publishFlag=1&pageNo=1&pageSize=20&column=1476"
        val connection = (URL(JIMU_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 8000
            doOutput = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Referer", "https://www.ctdsb.net/")
            setRequestProperty("token", token)
            setRequestProperty("requestTime", requestTime.toString())
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("极目新闻 API HTTP $code")
            val raw = connection.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
            val root = JSONObject(raw)
            if (root.optInt("suc") != 1) {
                throw IllegalStateException("极目新闻 API 返回失败")
            }
            val contentList = root.optJSONObject("data")?.optJSONArray("contentList")
                ?: return emptyList()
            val now = System.currentTimeMillis()
            val cutoff = now - 30L * 24L * 60L * 60L * 1000L
            val results = mutableListOf<NewsItem>()
            for (index in 0 until contentList.length()) {
                val item = contentList.optJSONObject(index) ?: continue
                val type = item.optInt("contentType")
                if (type !in setOf(5, 6, 9, 11)) continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val publishedText = item.optString("publishDetailedTime")
                    .ifBlank { item.optString("creationTime") }
                val publishedAt = try {
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                    }.parse(publishedText)?.time ?: 0L
                } catch (_: Exception) {
                    0L
                }
                if (publishedAt < cutoff) continue
                val contentId = item.optLong("contentId")
                val channelId = item.optInt("channelId", 1476)
                val creationMonth = item.optString("creationTime").take(7).replace("-", "")
                val rawLink = when (type) {
                    5, 6, 9, 11 -> if (contentId > 0L && creationMonth.length == 6) {
                        "/c${channelId}_${creationMonth}/${contentId}.html"
                    } else item.optString("shareUrl")
                    else -> item.optString("shareUrl")
                }
                val link = when {
                    rawLink.startsWith("https://") || rawLink.startsWith("http://") -> rawLink
                    rawLink.startsWith("/") -> "https://www.ctdsb.net$rawLink"
                    else -> ""
                }
                if (link.isBlank()) continue
                val summary = item.optString("summarySth")
                    .ifBlank { item.optString("summary") }
                    .ifBlank { item.optString("introduction") }
                val source = item.optString("source").ifBlank { sourceName }
                results.add(NewsItem(title, link, summary, publishedAt, setOf(source)))
            }
            return results
        } finally {
            connection.disconnect()
        }
    }

    private fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
    }

    private fun normalizeLink(link: String): String =
        Uri.parse(link).buildUpon().fragment(null).build().toString().trimEnd('/')

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                val parsed = formatter.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try the next common RSS date format.
            }
        }
        return 0L
    }

    private fun renderItems(items: List<NewsItem>) {
        listContainer.removeAllViews()
        if (items.isEmpty()) {
            addText("当前没有可显示的新闻。请检查网络或稍后手动刷新。", 15f, 0xFF536477.toInt())
            return
        }
        items.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            card.addView(TextView(this).apply {
                text = item.title
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF172333.toInt())
            })
            card.addView(TextView(this).apply {
                text = item.sourceNames.sorted().joinToString(" · ")
                textSize = 11f
                setTextColor(0xFF356B91.toInt())
                setPadding(0, dp(5), 0, dp(2))
            })
            card.addView(TextView(this).apply {
                text = if (item.publishedAt > 0L) formatDate(item.publishedAt) else "发布时间未提供"
                textSize = 11f
                setTextColor(0xFF738195.toInt())
                setPadding(0, dp(2), 0, dp(6))
            })
            if (item.summary.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = Html.fromHtml(item.summary, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                    textSize = 13f
                    setTextColor(0xFF46566A.toInt())
                    maxLines = 4
                })
            }
            card.setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
                } catch (_: Exception) {
                    statusView.text = "无法打开新闻链接"
                }
            }
            listContainer.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(9) })
        }
    }

    private fun addText(value: String, size: Float, color: Int) {
        listContainer.addView(TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(dp(4), dp(14), dp(4), dp(14))
        })
    }

    private fun formatDate(timestamp: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

    private fun clockNow(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}