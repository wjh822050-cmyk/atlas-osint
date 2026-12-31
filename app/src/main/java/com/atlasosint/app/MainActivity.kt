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

private val NEWS_FEEDS = listOf(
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
    NewsFeed("Home", "https://feeds.skynews.com/feeds/rss/home.xml"),
    NewsFeed("UK", "https://feeds.skynews.com/feeds/rss/uk.xml"),
    NewsFeed("World", "https://feeds.skynews.com/feeds/rss/world.xml"),
    NewsFeed("US", "https://feeds.skynews.com/feeds/rss/us.xml"),
    NewsFeed("Business", "https://feeds.skynews.com/feeds/rss/business.xml"),
    NewsFeed("Politics", "https://feeds.skynews.com/feeds/rss/politics.xml"),
    NewsFeed("Technology", "https://feeds.skynews.com/feeds/rss/technology.xml"),
    NewsFeed("Entertainment", "https://feeds.skynews.com/feeds/rss/entertainment.xml"),
    NewsFeed("Strange News", "https://feeds.skynews.com/feeds/rss/strange.xml"),
    NewsFeed("CNN", "https://news.google.com/rss/search?q=when:24h+site:cnn.com+-intitle:sitemap+-site:cnn.com/business/calculators&hl=en-US&gl=US&ceid=US:en"),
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
    NewsFeed("RFI（English，官方 RSS）", "https://www.rfi.fr/en/rss"),
    NewsFeed("联合国新闻 UN News（中文全部新闻，官方 RSS）", "https://news.un.org/feed/subscribe/zh/news/all/rss.xml"),
    NewsFeed("联合国新闻 UN News（English All News，官方 RSS）", "https://news.un.org/feed/subscribe/en/news/all/rss.xml"),
    NewsFeed("联合国新闻 ONU Info（Français，官方 RSS）", "https://news.un.org/feed/subscribe/fr/news/all/rss.xml"),
    NewsFeed("联合国新闻 Noticias ONU（Español，官方 RSS）", "https://news.un.org/feed/subscribe/es/news/all/rss.xml"),
    NewsFeed("联合国新闻 أخبار الأمم المتحدة（العربية，官方 RSS）", "https://news.un.org/feed/subscribe/ar/news/all/rss.xml"),
    NewsFeed("联合国新闻 Новости ООН（Русский，官方 RSS）", "https://news.un.org/feed/subscribe/ru/news/all/rss.xml"),
    NewsFeed("GDELT DOC 2.0（全球新闻检索，近 24 小时）", "https://api.gdeltproject.org/api/v2/doc/doc?query=(war%20OR%20conflict%20OR%20military%20OR%20politics%20OR%20election%20OR%20diplomacy%20OR%20sanctions%20OR%20protest%20OR%20crisis%20OR%20attack%20OR%20strike%20OR%20Taiwan%20OR%20Ukraine%20OR%20Russia%20OR%20China%20OR%20Israel%20OR%20Iran)&mode=ArtList&format=rss&maxrecords=75&timespan=1d&sort=DateDesc"),
    NewsFeed("自由时报（全部新闻，官方 RSS）", "https://news.ltn.com.tw/rss/all.xml"),
    NewsFeed("海湾新闻 Gulf News（官方 RSS）", "https://gulfnews.com/feed"),
    NewsFeed("中国政府网（最新政策，RSSHub）", "https://rsshub.app/gov/zhengce/zuixin"),
    NewsFeed("中国国防部（官方站点内容，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Amod.gov.cn%2Fgfbw%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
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
    NewsFeed("央视网 CCTV（新闻频道，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Acctv.com%2Fnews%2F+OR+site%3Anews.cctv.com%2F+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("央视网（新闻频道，Google News RSS 聚合）", "https://news.google.com/rss/search?q=site%3Anews.cctv.com+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("国是直通车（Google News RSS 聚合）", "https://news.google.com/rss/search?q=%22%E5%9B%BD%E6%98%AF%E7%9B%B4%E9%80%9A%E8%BD%A6%22&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
    NewsFeed("中国新闻社（中新网即时新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/scroll-news.xml"),
    NewsFeed("中国新闻社（国际新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/world.xml"),
    NewsFeed("中国新闻社（财经新闻，官方 RSS）", "https://www.chinanews.com.cn/rss/finance.xml"),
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
    NewsFeed("印度时报 The Times of India（国际新闻，官方 RSS）", "https://timesofindia.indiatimes.com/rssfeeds/296589292.cms")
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
    private val executor: ExecutorService = Executors.newFixedThreadPool(NEWS_FEEDS.size + 1)
    private lateinit var statusView: TextView
    private lateinit var refreshButton: Button
    private lateinit var listContainer: LinearLayout
    private lateinit var feedContainer: LinearLayout
    private val feedStatusViews = mutableListOf<TextView>()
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
            setPadding(dp(16), dp(14), dp(16), dp(12))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        root.addView(TextView(this).apply {
            text = "ATLAS OSINT"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
        })
        root.addView(TextView(this).apply {
            text = "以色列时报（3 个 RSS 分类）+ 观察者网 + BBC NEWS（15 个分类）+ 中央社 CNA（11 个官方繁體中文 RSS 分类）+ SKY NEWS + CNN + REUTERS + 大陆委员会 + 聚焦中国 + STRAITS TIMES + 联合早报 + DW + 新华社 + 自由亚洲电台 + 美国之音 + 首都之窗 + 联合国新闻（中文、英语、法语、西班牙语、阿拉伯语、俄语官方 RSS）+ GDELT DOC 2.0 + 自由时报 + 海湾新闻 Gulf News + RFI 法广（中文与英文官方 RSS）+ 中国政府网 + 中国国防部 + 中国司法部 + 中国教育部（新闻/政府信息公开/政策文件）+ 美国司法部（官方新闻稿）+ 美国国防部（新闻/公告/新闻稿/演讲/文字记录/合同/专题/照片）+ 美国国务院（15 个官方 RSS 分类）+ ISW + GFW Report + 国际特赦组织 Amnesty International + 腾讯新闻 + Liveuamap + 新京报 + Bellingcat + 克里姆林宫（官方 Atom）+ 乌克兰总统府 + 焦点 Focus（中文官方 RSS）+ 中国新闻网/中国新闻社（即时、国际、财经、要闻导读官方 RSS）+ 世界银行 World Bank Group + 界面新闻 + 央视网 + 国是直通车 + 印度时报 The Times of India（头条/印度/国际 3 个官方 RSS）+ X · 新闻时间线"
            textSize = 13f
            setTextColor(0xFF536477.toInt())
            setPadding(0, dp(5), 0, dp(12))
        })
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusView = TextView(this).apply {
            text = "准备刷新 ${NEWS_FEEDS.size} 个新闻订阅源"
            textSize = 13f
            setTextColor(0xFF536477.toInt())
        }
        controls.addView(statusView, LinearLayout.LayoutParams(0, dp(48), 1f))
        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshNews() }
        }
        controls.addView(refreshButton)
        root.addView(controls)
        root.addView(TextView(this).apply {
            text = "以色列时报 3 个 RSS（官方站点 feed：全部新闻、以色列与地区、突发实时）+ 观察者网头条（RSSHub 第三方生成）+ BBC News 15 个 RSS 分类（Top/World/Asia/China/Europe/Middle East/US & Canada/Africa/UK/Politics/Business/Technology/Science/Health/Arts）+ 中央社 CNA 11 个官方繁體中文 RSS 分类（政治/国际/两岸/财经/科技/生活/社会/地方/文化/运动/娱乐）+ Sky News 9 分类 + CNN + Reuters + 大陆委员会 + 聚焦中国 + The Straits Times + 联合早报 + DW + 新华社（新华网新闻，由 RSSHub 生成）+ 自由亚洲电台普通话（官方 RSS）+ 美国之音中文（官方 RSS）+ 首都之窗（Google News RSS 聚合，内容来自北京市政府门户网站）+ 联合国新闻 UN News（六种联合国官方语言：中文、英语、法语、西班牙语、阿拉伯语、俄语，全部新闻 RSS）+ GDELT DOC 2.0（全球新闻检索，近 24 小时，官方 API RSS）+ 自由时报（官方 RSS，全部新闻）+ RFI 法广（中文与英文官方 RSS）+ 中国政府网（最新政策，RSSHub）+ 中国国防部（官方站点内容，Google News RSS 聚合）+ ISW（战争研究所，Google News RSS 聚合）+ GFW Report（官方 RSS）+ 国际特赦组织 Amnesty International（全球英文官方 RSS）+ Liveuamap（Google News RSS 聚合）+ 新京报（Google News RSS 聚合，限定 bjnews.com.cn）+ Bellingcat（官方 RSS）+ 克里姆林宫（官方 Atom）+ 中国新闻网/中国新闻社（即时、国际、财经、要闻导读官方 RSS）+ 印度时报 The Times of India（头条/印度/国际 3 个官方 RSS）+ X · 并行采集 · 时间倒序 · 去重；联合早报由 RSSHub 生成，Reuters 通过 Google News 聚合，X 通过公开 RSS 服务"
            textSize = 12f
            setTextColor(0xFF68788A.toInt())
            setPadding(0, dp(2), 0, dp(10))
        })
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val scrollContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        feedContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        feedContainer.addView(TextView(this).apply {
            text = "已配置来源（${NEWS_FEEDS.size}）"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
            setPadding(0, dp(12), 0, dp(8))
        })
        feedStatusViews.clear()
        NEWS_FEEDS.forEachIndexed { index, feed ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(7), dp(9), dp(7))
                setBackgroundColor(if (index % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFF0F3F7.toInt())
            }
            row.addView(TextView(this).apply {
                text = feed.name
                textSize = 13f
                setTextColor(0xFF26384B.toInt())
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val state = TextView(this).apply {
                text = "等待刷新"
                textSize = 11f
                setTextColor(0xFF738195.toInt())
            }
            feedStatusViews.add(state)
            row.addView(state)
            feedContainer.addView(row)
        }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollContent.addView(feedContainer)
        scrollContent.addView(TextView(this).apply {
            text = "最新情报与新闻"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF172333.toInt())
            setPadding(0, dp(16), 0, dp(8))
        })
        scrollContent.addView(listContainer)
        scroll.addView(scrollContent)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun refreshNews() {
        if (refreshing || isFinishing) return
        refreshing = true
        feedStatusViews.forEach { it.text = "获取中…"; it.setTextColor(0xFF356B91.toInt()) }
        refreshButton.isEnabled = false
        refreshButton.text = "刷新中…"
        statusView.text = "正在并行获取中央社 CNA（11 个官方繁體中文分类）、以色列时报、观察者网、BBC News、Sky News、CNN、Reuters、大陆委员会、聚焦中国、The Straits Times、联合早报、德国之声 DW、新华社、自由亚洲电台、美国之音、首都之窗、联合国新闻（六种语言）、GDELT DOC 2.0、自由时报、海湾新闻 Gulf News、RFI 法广、中国政府网、中国国防部、中国司法部、中国教育部（新闻/政府信息公开/政策文件）、美国司法部、美国国防部（8 个官方 RSS 分类）、美国国务院（15 个官方 RSS 分类）、ISW、GFW Report、国际特赦组织 Amnesty International、腾讯新闻、Liveuamap、新京报、Bellingcat、克里姆林宫、乌克兰总统府、中国新闻网/中国新闻社（即时/国际/财经/要闻导读）、世界银行 World Bank Group、界面新闻、央视网、国是直通车、印度时报 The Times of India（3 个官方 RSS）和 X 公开内容"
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
                    results.forEachIndexed { index, result ->
                        feedStatusViews.getOrNull(index)?.apply {
                            text = if (result.error == null) "成功 · ${result.items.size} 条" else "失败"
                            setTextColor(if (result.error == null) 0xFF28734A.toInt() else 0xFFB54735.toInt())
                        }
                    }
                    renderItems(merged)
                    val failed = results.filter { it.error != null }
                    statusView.text = "完成 ${successful.size}/${NEWS_FEEDS.size} 个来源 · ${merged.size} 条去重新闻 · ${clockNow()}" +
                        if (failed.isEmpty()) "" else " · 失败 ${failed.size} 个"
                    if (failed.isNotEmpty()) {
                        val details = failed.joinToString("；") { "${it.feed.name}: ${it.error}" }
                        addText("来源异常：$details", 12f, 0xFF9A4B32.toInt())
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