package com.atlasosint.app

import android.content.Context
import android.text.Html
import android.text.Spanned
import android.text.style.URLSpan
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Locale
import java.util.TimeZone

data class NtdItem(
    val id: String,
    val language: String,
    val section: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)
data class NtdRefreshResult(
    val success: Boolean,
    val added: Int,
    val pagesSucceeded: Int,
    val pagesFailed: Int,
    val message: String
)

object NtdFeedRepository {
    private const val PREFS = "ntd_multilingual_public"
    private const val ITEMS = "items"
    private const val FRONTIER = "html_frontier"
    private const val API_CURSORS = "api_cursors"
    private const val RSS_CURSOR = "rss_cursor"
    private const val ROOT_CURSOR = "html_root_cursor"
    private const val MAX_HTML_PAGES = 24
    private const val MAX_ITEMS = 30000
    private const val PAGE_SIZE = 100

    private data class Page(val language: String, val section: String, val url: String)
    private data class HtmlSource(val language: String, val host: String, val roots: List<Page>)
    private data class ApiSource(val language: String, val label: String, val endpoint: String)
    private data class VideoSource(val language: String, val label: String, val channelId: String)
    private data class ParsedPage(val items: List<NtdItem>, val next: List<Page>)

    private val apiSources = listOf(
        ApiSource("fr", "NTD Français", "https://ntdtv.fr/wp-json/wp/v2/posts"),
        ApiSource("ko", "NTD 한국어", "https://www.ntdtv.kr/wp-json/wp/v2/posts"),
        ApiSource("he", "NTD עברית", "https://ntdtv.co.il/wp-json/wp/v2/posts")
    )

    // Verified official NTD YouTube channels. Their public Atom feeds expose new uploads.
    private val videoSources = listOf(
        VideoSource("en", "YouTube · NTD", "UC8Ioh4atNDO5a0Vy2qFmauQ"),
        VideoSource("zh", "YouTube · 新唐人電視台", "UCdbvc-yJ4JQjNGTgFiJIZNA"),
        VideoSource("ja", "YouTube · NTDTVJP", "UChqot50AxJ3BtvAXFXc-JYw"),
        VideoSource("fr", "YouTube · NTD France", "UCIWw8PPP5OPNkDCLBrG9zVA"),
        VideoSource("he", "YouTube · NTD Hebrew", "UCm5SSxaO740GEwbxNpZXLJQ"),
        VideoSource("sv", "YouTube · NTD Sverige", "UCt44Rfi9o_ZrLZirVhY-ZjQ")
    )

    // Official public editions and public category/archive entry points discovered from NTD site navigation.
    private val htmlSources = listOf(
        HtmlSource("en", "www.ntd.com", listOf(
            Page("en", "Home", "https://www.ntd.com/"),
            Page("en", "U.S.", "https://www.ntd.com/us"),
            Page("en", "China", "https://www.ntd.com/china"),
            Page("en", "World", "https://www.ntd.com/world"),
            Page("en", "Politics", "https://www.ntd.com/politics"),
            Page("en", "Business", "https://www.ntd.com/business"),
            Page("en", "Health", "https://www.ntd.com/health-news"),
            Page("en", "Entertainment", "https://www.ntd.com/entertainment"),
            Page("en", "Sports", "https://www.ntd.com/sports"),
            Page("en", "NTD+", "https://www.ntd.com/ntdplus"),
            Page("en", "News", "https://www.ntd.com/news"),
            Page("en", "Live", "https://www.ntd.com/live"),
            Page("en", "Video archive", "https://www.ntd.com/video"),
            Page("en", "Programs", "https://www.ntd.com/programs"),
            Page("en", "NTD+ shows", "https://www.ntd.com/ntdplus/shows"),
            Page("en", "NTD+ live", "https://www.ntd.com/ntdplus/live-now"),
            Page("en", "Tiffany Meier Tonight", "https://www.ntd.com/ntdplus/tiffany-meier-tonight"),
            Page("en", "Capitol Report", "https://www.ntd.com/ntdplus/capitol-report"),
            Page("en", "NTD Evening News", "https://www.ntd.com/ntdplus/ntd-evening-news"),
            Page("en", "China in Focus", "https://www.ntd.com/ntdplus/china-in-focus"),
            Page("en", "NTD Good Morning", "https://www.ntd.com/ntdplus/ntd-good-morning"),
            Page("en", "NTD News Today", "https://www.ntd.com/ntdplus/ntd-news-today"),
            Page("en", "NTD Newsroom", "https://www.ntd.com/ntdplus/ntd-newsroom"),
            Page("en", "Piano Talks", "https://www.ntd.com/ntdplus/piano-talks"),
            Page("en", "Vital Signs", "https://www.ntd.com/ntdplus/vital-signs"),
            Page("en", "China Insider Full Episodes", "https://www.ntd.com/china-insider-full-episodes"),
            Page("en", "China Uncensored", "https://www.ntd.com/china-uncensored"),
            Page("en", "Canada edition", "https://ntdtv.ca/"),
            Page("en", "Canada headlines", "https://ntdtv.ca/category/headline-news/"),
            Page("en", "Canada world news", "https://ntdtv.ca/category/program-channel/world-news/"),
            Page("en", "Canada China news", "https://ntdtv.ca/category/program-channel/china-news/"),
            Page("en", "Canada commentary", "https://ntdtv.ca/category/commentary/"),
            Page("en", "Canada culture", "https://ntdtv.ca/category/culture/"),
            Page("en", "Canada life and health", "https://ntdtv.ca/category/life-health/"),
            Page("en", "Canada science and tech", "https://ntdtv.ca/category/science-tech/")
        )),
        HtmlSource("zh-TW", "www.ntdtv.com", listOf(
            Page("zh-TW", "正體中文首頁", "https://www.ntdtv.com/b5/"),
            Page("zh-TW", "新聞", "https://www.ntdtv.com/b5/news"),
            Page("zh-TW", "節目", "https://www.ntdtv.com/b5/programs"),
            Page("zh-TW", "頭條", "https://www.ntdtv.com/b5/headline-news.html"),
            Page("zh-TW", "即時", "https://www.ntdtv.com/b5/instant-news.html"),
            Page("zh-TW", "推薦", "https://www.ntdtv.com/b5/editor-pickup.html"),
            Page("zh-TW", "博覽", "https://www.ntdtv.com/b5/culture-world.html"),
            Page("zh-TW", "評論訪談", "https://www.ntdtv.com/b5/commentary"),
            Page("zh-TW", "國際", "https://www.ntdtv.com/b5/news/international"),
            Page("zh-TW", "美國", "https://www.ntdtv.com/b5/news/us"),
            Page("zh-TW", "大陸", "https://www.ntdtv.com/b5/news/china"),
            Page("zh-TW", "港澳", "https://www.ntdtv.com/b5/news/hongkong-macau"),
            Page("zh-TW", "台灣", "https://www.ntdtv.com/b5/news/taiwan"),
            Page("zh-TW", "財經", "https://www.ntdtv.com/b5/news/international-finance"),
            Page("zh-TW", "科技", "https://www.ntdtv.com/b5/news/technology"),
            Page("zh-TW", "視頻", "https://www.ntdtv.com/b5/pickup-videos.html"),
            Page("zh-TW", "專題", "https://www.ntdtv.com/b5/topics"),
            Page("zh-TW", "直播", "https://www.ntdtv.com/b5/live-tv"),
            Page("zh-TW", "節目表", "https://www.ntdtv.com/b5/program-schedule"),
            Page("zh-TW", "新聞節目", "https://www.ntdtv.com/b5/programs/news-video"),
            Page("zh-TW", "全球新聞", "https://www.ntdtv.com/b5/programs/ntd-global-news"),
            Page("zh-TW", "環球直擊", "https://www.ntdtv.com/b5/programs/global-watch"),
            Page("zh-TW", "中國禁聞", "https://www.ntdtv.com/b5/programs/china-forbidden-news"),
            Page("zh-TW", "軍事", "https://www.ntdtv.com/b5/news/military-affairs"),
            Page("zh-TW", "娛樂", "https://www.ntdtv.com/b5/supplement/entertainment"),
            Page("zh-TW", "體育", "https://www.ntdtv.com/b5/supplement/sports"),
            Page("zh-TW", "生活", "https://www.ntdtv.com/b5/supplement/life"),
            Page("zh-TW", "文化歷史", "https://www.ntdtv.com/b5/supplement/culture-and-history")
        )),
        HtmlSource("zh-CN", "www.ntdtv.com", listOf(
            Page("zh-CN", "简体中文首页", "https://www.ntdtv.com/gb/"),
            Page("zh-CN", "新闻", "https://www.ntdtv.com/gb/news"),
            Page("zh-CN", "节目", "https://www.ntdtv.com/gb/programs"),
            Page("zh-CN", "头条", "https://www.ntdtv.com/gb/headline-news.html"),
            Page("zh-CN", "即时", "https://www.ntdtv.com/gb/instant-news.html"),
            Page("zh-CN", "推荐", "https://www.ntdtv.com/gb/editor-pickup.html"),
            Page("zh-CN", "博览", "https://www.ntdtv.com/gb/culture-world.html"),
            Page("zh-CN", "评论访谈", "https://www.ntdtv.com/gb/commentary"),
            Page("zh-CN", "国际", "https://www.ntdtv.com/gb/news/international"),
            Page("zh-CN", "美国", "https://www.ntdtv.com/gb/news/us"),
            Page("zh-CN", "大陆", "https://www.ntdtv.com/gb/news/china"),
            Page("zh-CN", "港澳", "https://www.ntdtv.com/gb/news/hongkong-macau"),
            Page("zh-CN", "台湾", "https://www.ntdtv.com/gb/news/taiwan"),
            Page("zh-CN", "财经", "https://www.ntdtv.com/gb/news/international-finance"),
            Page("zh-CN", "科技", "https://www.ntdtv.com/gb/news/technology"),
            Page("zh-CN", "视频", "https://www.ntdtv.com/gb/pickup-videos.html"),
            Page("zh-CN", "专题", "https://www.ntdtv.com/gb/topics"),
            Page("zh-CN", "直播", "https://www.ntdtv.com/gb/live-tv"),
            Page("zh-CN", "节目表", "https://www.ntdtv.com/gb/program-schedule"),
            Page("zh-CN", "军事", "https://www.ntdtv.com/gb/news/military-affairs"),
            Page("zh-CN", "娱乐", "https://www.ntdtv.com/gb/supplement/entertainment"),
            Page("zh-CN", "体育", "https://www.ntdtv.com/gb/supplement/sports"),
            Page("zh-CN", "生活", "https://www.ntdtv.com/gb/supplement/life"),
            Page("zh-CN", "文化历史", "https://www.ntdtv.com/gb/supplement/culture-and-history")
        )),
        HtmlSource("ru", "ntdtv.ru", listOf(
            Page("ru", "Главная", "https://ntdtv.ru/"),
            Page("ru", "Все новости", "https://ntdtv.ru/vse-novosti"),
            Page("ru", "Экономика", "https://ntdtv.ru/c/novosti-ekonomiki"),
            Page("ru", "Политика", "https://ntdtv.ru/c/novosti-politiki"),
            Page("ru", "Общество", "https://ntdtv.ru/c/obshchestvo"),
            Page("ru", "Происшествия", "https://ntdtv.ru/c/novosti-proisshestviy"),
            Page("ru", "Наука", "https://ntdtv.ru/c/novosti-nauki"),
            Page("ru", "Спорт", "https://ntdtv.ru/c/novosti-sporta"),
            Page("ru", "Авто", "https://ntdtv.ru/c/novosti-avto"),
            Page("ru", "Культура", "https://ntdtv.ru/c/novosti-kultury"),
            Page("ru", "Китай", "https://ntdtv.ru/c/novosti-kitaya"),
            Page("ru", "Здоровье", "https://ntdtv.ru/c/zdorove")
        )),
        HtmlSource("ja", "www.ntdtv.jp", listOf(
            Page("ja", "トップ", "https://www.ntdtv.jp/"),
            Page("ja", "新着", "https://www.ntdtv.jp/category/latest-post/"),
            Page("ja", "動画ニュース", "https://www.ntdtv.jp/category/video-news/"),
            Page("ja", "日本", "https://www.ntdtv.jp/category/japan/"),
            Page("ja", "世界", "https://www.ntdtv.jp/category/world/"),
            Page("ja", "アジア", "https://www.ntdtv.jp/category/world/asia2/"),
            Page("ja", "中国", "https://www.ntdtv.jp/category/world/china/"),
            Page("ja", "欧米", "https://www.ntdtv.jp/category/world/oubei/"),
            Page("ja", "経済", "https://www.ntdtv.jp/category/economic/"),
            Page("ja", "ニュース解毒", "https://www.ntdtv.jp/category/news-detox/"),
            Page("ja", "インスパイア", "https://www.ntdtv.jp/category/inspiring/"),
            Page("ja", "ライフスタイル", "https://www.ntdtv.jp/category/lifestyle/"),
            Page("ja", "エンタメ", "https://www.ntdtv.jp/category/entertainment/"),
            Page("ja", "スポーツ", "https://www.ntdtv.jp/category/sports/")
        )),
        HtmlSource("sv", "www.ntdtv.se", listOf(
            Page("sv", "Start", "https://www.ntdtv.se/"),
            Page("sv", "Nyheter", "https://www.ntdtv.se/nyheter/"),
            Page("sv", "USA", "https://www.ntdtv.se/usa"),
            Page("sv", "Kina", "https://www.ntdtv.se/kina"),
            Page("sv", "Europa", "https://www.ntdtv.se/europa"),
            Page("sv", "Världen", "https://www.ntdtv.se/varlden"),
            Page("sv", "Kultur", "https://www.ntdtv.se/kultur"),
            Page("sv", "Filmer", "https://www.ntdtv.se/filmer")
        )),
        HtmlSource("es", "rumble.com", listOf(
            Page("es", "NTD en español", "https://rumble.com/c/NTDEspanol"),
            Page("es", "NTD en español · Videos", "https://rumble.com/c/NTDEspanol/videos")
        )),
        HtmlSource("vi", "www.ntdvn.com", listOf(
            Page("vi", "NTD Tiếng Việt", "https://www.ntdvn.com/")
        )),
        HtmlSource("fr", "ntdtv.fr", listOf(
            Page("fr", "Actualités", "https://ntdtv.fr/actualites/"),
            Page("fr", "Reportages", "https://ntdtv.fr/reportages/"),
            Page("fr", "Podcasts", "https://ntdtv.fr/podcasts/"),
            Page("fr", "Films", "https://ntdtv.fr/films/"),
            Page("fr", "Nouvel Angle", "https://ntdtv.fr/nouvel-angle/"),
            Page("fr", "Héritages", "https://ntdtv.fr/heritages/")
        )),
        HtmlSource("ko", "www.ntdtv.kr", listOf(Page("ko", "NTD 한국어", "https://www.ntdtv.kr/"))),
        HtmlSource("he", "ntdtv.co.il", listOf(
            Page("he", "NTD עברית", "https://ntdtv.co.il/"),
            Page("he", "Israel", "https://ntdtv.co.il/category/israel"),
            Page("he", "USA", "https://ntdtv.co.il/category/usa-news"),
            Page("he", "China", "https://ntdtv.co.il/category/china"),
            Page("he", "Geopolitics", "https://ntdtv.co.il/category/geopolitics"),
            Page("he", "Society", "https://ntdtv.co.il/category/society")
        )),
        HtmlSource("id", "ntdindonesia.com", listOf(Page("id", "NTD Indonesia", "https://ntdindonesia.com/"))),
        HtmlSource("uk", "ntdtv.com.ua", listOf(Page("uk", "NTD Україна", "https://ntdtv.com.ua/"))),
        HtmlSource("en", "rumble.com", listOf(
            Page("en", "Rumble · NTD", "https://rumble.com/c/NTDNews"),
            Page("en", "Rumble · NTD videos", "https://rumble.com/c/NTDNews/videos")
        )),
        HtmlSource("he", "rumble.com", listOf(
            Page("he", "Rumble · NTD Hebrew", "https://rumble.com/nTDHEBREW")
        )),
        // Public Telegram previews are readable without joining private groups or signing in.
        HtmlSource("en", "t.me", listOf(Page("en", "Telegram · NTD", "https://t.me/s/NTDNews"))),
        HtmlSource("zh-TW", "t.me", listOf(Page("zh-TW", "Telegram · 新唐人電視台", "https://t.me/s/NTDChinese"))),
        HtmlSource("he", "t.me", listOf(Page("he", "Telegram · NTD עברית", "https://t.me/s/NTD_Hebrew"))),
        HtmlSource("fr", "t.me", listOf(Page("fr", "Telegram · NTD Français", "https://t.me/s/NTDFrancais"))),
        HtmlSource("en", "ntdtv.ca", listOf(
            Page("en", "NTD Canada RSS", "https://ntdtv.ca/feed/"),
            Page("en", "NTD Canada", "https://ntdtv.ca/"),
            Page("en", "NTD Canada special coverage", "https://ntdtv.ca/category/featured-video/special-coverage/")
        )),
        HtmlSource("en", "facebook.com", listOf(Page("en", "Facebook · NTD", "https://www.facebook.com/NTDTelevision"))),
        HtmlSource("en", "x.com", listOf(Page("en", "X · NTD News", "https://x.com/NTDNews"))),
        HtmlSource("en", "instagram.com", listOf(Page("en", "Instagram · NTD News", "https://www.instagram.com/ntdnews/"))),
        HtmlSource("zh-TW", "facebook.com", listOf(Page("zh-TW", "Facebook · NTD Chinese", "https://www.facebook.com/ntdchinese"))),
        HtmlSource("zh-TW", "youtube.com", listOf(Page("zh-TW", "YouTube · NTD Chinese", "https://www.youtube.com/ntdchinese"))),
        HtmlSource("he", "facebook.com", listOf(Page("he", "Facebook · NTD Hebrew", "https://www.facebook.com/ntdhebrew"))),
        HtmlSource("sv", "facebook.com", listOf(Page("sv", "Facebook · NTD Sverige", "https://www.facebook.com/NTDNyheterSverige/")))
    )

    private val lock = Any()

    fun readSaved(context: Context): List<NtdItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                NtdItem(o.optString("id"), o.optString("language"), o.optString("section"),
                    o.optString("title"), o.optString("link"), o.optString("description"), o.optLong("publishedAt"))
            }.sortedWith(compareByDescending<NtdItem> { it.publishedAt > 0L }.thenByDescending { it.publishedAt })
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): NtdRefreshResult = synchronized(lock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = readSaved(context)
        val merged = LinkedHashMap<String, NtdItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }
        var succeeded = 0
        var failed = 0

        // English public RSS feed; pages are advanced gradually and deduplicated by canonical URL.
        val rssCursor = prefs.getInt(RSS_CURSOR, 2).coerceAtLeast(2)
        for (page in listOf(1, 2, rssCursor).distinct()) {
            try {
                val url = if (page == 1) "https://api.ntd.com/feed" else "https://api.ntd.com/feed?paged=" + page
                val items = fetchRss(url, "en", "NTD English")
                succeeded++
                items.forEach { merged.putIfAbsent(it.id, it) }
                if (page == rssCursor && items.isNotEmpty()) prefs.edit().putInt(RSS_CURSOR, rssCursor + 1).apply()
            } catch (_: Exception) { failed++ }
        }

        // Public video uploads from verified official NTD YouTube channels.
        videoSources.forEach { source ->
            try {
                val items = fetchYoutubeRss(source)
                succeeded++
                items.forEach { merged.putIfAbsent(it.id, it) }
            } catch (_: Exception) { failed++ }
        }

        // Official WordPress public APIs: French, Korean and Hebrew editions.
        val cursors = runCatching { JSONObject(prefs.getString(API_CURSORS, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val nextCursors = JSONObject()
        apiSources.forEach { source ->
            val cursor = cursors.optInt(source.language, 3)
            var nextCursor = cursor
            val pages = listOf(1, 2) + (if (cursor >= 3) (cursor until cursor + 2).toList() else emptyList())
            for (page in pages.distinct()) {
                try {
                    val items = fetchWpPage(source, page)
                    succeeded++
                    items.forEach { merged.putIfAbsent(it.id, it) }
                    if (page >= 3) {
                        nextCursor = if (items.size == PAGE_SIZE) page + 1 else -1
                        if (items.size < PAGE_SIZE) break
                    }
                } catch (_: Exception) {
                    failed++
                    if (page >= 3) { nextCursor = page; break }
                }
            }
            nextCursors.put(source.language, nextCursor)
        }
        prefs.edit().putString(API_CURSORS, nextCursors.toString()).apply()

        // HTML-only editions use official category indexes and a persistent crawl frontier.
        val frontier = ArrayDeque<Page>()
        val savedFrontier = runCatching { JSONArray(prefs.getString(FRONTIER, "[]") ?: "[]") }.getOrDefault(JSONArray())
        for (i in 0 until savedFrontier.length()) {
            val o = savedFrontier.optJSONObject(i) ?: continue
            frontier.addLast(Page(o.optString("language"), o.optString("section"), o.optString("url")))
        }
        val seeded = prefs.getBoolean("html_seeded", false)
        if (!seeded) {
            htmlSources.forEach { source -> source.roots.forEach { frontier.addLast(it) } }
            prefs.edit().putBoolean("html_seeded", true).apply()
        } else {
            // Rotate through every official language/section root without starving
            // the unfinished historical frontier.
            val allRoots = htmlSources.flatMap { it.roots }
            if (allRoots.isNotEmpty()) {
                val rootStart = Math.floorMod(prefs.getInt(ROOT_CURSOR, 0), allRoots.size)
                val rootCount = minOf(10, allRoots.size)
                repeat(rootCount) { offset ->
                    val root = allRoots[(rootStart + offset) % allRoots.size]
                    val rootUrl = normalize(root.url) ?: return@repeat
                    if (frontier.none { normalize(it.url) == rootUrl }) frontier.addLast(root)
                }
                prefs.edit().putInt(ROOT_CURSOR, (rootStart + rootCount) % allRoots.size).apply()
            }
        }

        val visited = HashSet<String>()
        val deferred = ArrayDeque<Page>()
        var pagesProcessed = 0
        while (frontier.isNotEmpty() && pagesProcessed < MAX_HTML_PAGES) {
            val page = frontier.removeFirst()
            val normalized = normalize(page.url) ?: continue
            if (!visited.add(normalized)) continue
            try {
                val html = fetchText(normalized)
                val parsed = parseHtmlPage(html, page)
                parsed.items.forEach { merged.putIfAbsent(it.id, it) }
                parsed.next.forEach { next ->
                    val n = normalize(next.url) ?: return@forEach
                    if (n !in visited && frontier.none { normalize(it.url) == n } && deferred.none { normalize(it.url) == n }) {
                        deferred.addLast(next.copy(url = n))
                    }
                }
                succeeded++
            } catch (_: Exception) {
                failed++
                deferred.addLast(page)
            }
            pagesProcessed++
        }
        while (frontier.isNotEmpty() && deferred.size < 3000) deferred.addLast(frontier.removeFirst())
        val saved = JSONArray()
        deferred.take(3000).forEach { p ->
            saved.put(JSONObject().apply {
                put("language", p.language); put("section", p.section); put("url", p.url)
            })
        }
        prefs.edit().putString(FRONTIER, saved.toString()).apply()

        val sorted = merged.values.sortedWith(compareByDescending<NtdItem> { it.publishedAt > 0L }.thenByDescending { it.publishedAt }).take(MAX_ITEMS)
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("language", item.language); put("section", item.section)
                put("title", item.title); put("link", item.link); put("description", item.description)
                put("publishedAt", item.publishedAt)
            })
        }
        prefs.edit().putString(ITEMS, array.toString()).apply()
        val added = sorted.count { item -> old.none { it.id == item.id } }
        val message = when {
            failed == 0 -> "新唐人多语言公开内容更新成功"
            succeeded > 0 -> "新唐人部分语言/栏目更新成功，历史目录继续分批归档"
            else -> "新唐人本次更新失败，已保留本地资料"
        }
        NtdRefreshResult(succeeded > 0, added, succeeded, failed, message)
    }

    private fun fetchYoutubeRss(source: VideoSource): List<NtdItem> {
        val connection = open("https://www.youtube.com/feeds/videos.xml?channel_id=" + source.channelId)
        try {
            val parser = Xml.newPullParser()
            parser.setInput(connection.inputStream, "UTF-8")
            val out = mutableListOf<NtdItem>()
            var inEntry = false
            var tag = ""
            var title = ""
            var videoId = ""
            var published = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                        if (tag == "entry") {
                            inEntry = true; title = ""; videoId = ""; published = ""
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inEntry) {
                        when (tag) {
                            "title" -> title += parser.text.orEmpty()
                            "videoid" -> videoId += parser.text.orEmpty()
                            "published", "updated" -> published += parser.text.orEmpty()
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name.equals("entry", true)) {
                        val id = videoId.trim()
                        val cleanTitle = clean(title)
                        if (id.isNotBlank() && cleanTitle.isNotBlank()) {
                            val link = "https://www.youtube.com/watch?v=" + id
                            out.add(NtdItem("youtube:" + id, source.language, source.label,
                                cleanTitle, link, "NTD 官方 YouTube 视频；公开订阅源条目。", parseDate(published)))
                        }
                        inEntry = false
                    }
                }
                event = parser.next()
            }
            return out
        } finally { connection.disconnect() }
    }

    private fun fetchWpPage(source: ApiSource, page: Int): List<NtdItem> {
        val url = source.endpoint + "?per_page=" + PAGE_SIZE + "&page=" + page +
            "&_fields=id,date_gmt,link,title,excerpt,categories"
        val body = try {
            fetchText(url)
        } catch (e: Exception) {
            if (e.message.orEmpty().contains("HTTP 400")) return emptyList()
            throw e
        }
        val a = JSONArray(body)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val link = o.optString("link")
            val title = rendered(o.optJSONObject("title")?.optString("rendered").orEmpty())
            if (title.isBlank() || !link.startsWith("https://")) return@mapNotNull null
            val excerpt = rendered(o.optJSONObject("excerpt")?.optString("rendered").orEmpty())
            NtdItem(source.language + ":" + o.optLong("id"), source.language, source.label, title,
                link, excerpt.take(1200), parseDate(o.optString("date_gmt")))
        }
    }

    private fun fetchRss(url: String, language: String, section: String): List<NtdItem> {
        val connection = open(url)
        try {
            val parser = Xml.newPullParser()
            parser.setInput(connection.inputStream, "UTF-8")
            val out = mutableListOf<NtdItem>()
            var inItem = false
            var tag = ""
            var title = ""
            var link = ""
            var description = ""
            var date = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.lowercase(Locale.ROOT)
                        if (tag == "item" || tag == "entry") {
                            inItem = true; title = ""; link = ""; description = ""; date = ""
                        } else if (inItem && tag == "link") {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) link = href
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                        when (tag) {
                            "title" -> title += parser.text
                            "link" -> link += parser.text
                            "description", "summary", "content:encoded" -> description += parser.text
                            "pubdate", "published", "updated", "dc:date" -> date += parser.text
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name.equals("item", true) || parser.name.equals("entry", true)) {
                        if (title.isNotBlank() && link.startsWith("https://")) {
                            out.add(NtdItem(link, language, section, clean(title), link, clean(description).take(1200), parseDate(date)))
                        }
                        inItem = false
                    }
                }
                event = parser.next()
            }
            return out
        } finally { connection.disconnect() }
    }

    private fun parseHtmlPage(html: String, page: Page): ParsedPage {
        val sp = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)
        val spans = (sp as? Spanned)?.getSpans(0, sp.length, URLSpan::class.java)
            ?.sortedBy { sp.getSpanStart(it) } ?: return ParsedPage(emptyList(), emptyList())
        val items = mutableListOf<NtdItem>()
        val next = mutableListOf<Page>()
        spans.forEachIndexed { index, span ->
            val start = sp.getSpanStart(span)
            val end = sp.getSpanEnd(span)
            if (start < 0 || end <= start) return@forEachIndexed
            val href = normalize(span.url) ?: resolveAgainst(page.url, span.url) ?: return@forEachIndexed
            if (!allowedHost(href, page.language)) return@forEachIndexed
            val title = sp.subSequence(start, end).toString().replace(Regex("\\s+"), " ").trim()
            if (title.isBlank()) return@forEachIndexed
            if (isArticle(href, page.language)) {
                val nextStart = spans.getOrNull(index + 1)?.let { sp.getSpanStart(it) } ?: sp.length
                val excerpt = sp.subSequence(end, minOf(nextStart.coerceAtLeast(end), end + 1000)).toString()
                val section = if (page.section.isBlank()) page.language else page.section
                items.add(NtdItem(href, page.language, section, title.take(300), href, clean(excerpt), parseDate(href + " " + excerpt)))
            } else if (isPagination(href, title)) {
                next.add(Page(page.language, page.section, href))
            }
        }
        return ParsedPage(items.distinctBy { it.id }, next.distinctBy { it.url })
    }

    private fun isArticle(value: String, language: String): Boolean {
        val u = runCatching { URL(value) }.getOrNull() ?: return false
        val path = u.path
        val host = u.host.lowercase(Locale.ROOT)
        if ((host == "t.me" || host == "telegram.me") && Regex("/s/[^/]+/\\d+").containsMatchIn(path)) return true
        if (host == "ntdtv.ca" && path.length > 1 && !path.startsWith("/category/")) return true
        if (host == "ntdtv.fr" && path.length > 1 && !path.contains("/page/") && !path.startsWith("/category/")) return true
        if (host == "ntdtv.co.il" && path.length > 1 && !path.startsWith("/category/")) return true
        if (host == "www.ntd.com" && path.startsWith("/ntdplus/")) return true
        if ((host == "x.com" || host == "twitter.com") && Regex("/[^/]+/status/\\d+").containsMatchIn(path)) return true
        if ((host == "facebook.com" || host == "www.facebook.com") &&
            (path.contains("/posts/") || path.contains("/videos/") || path.contains("/reel/"))) return true
        if ((host == "instagram.com" || host == "www.instagram.com") &&
            (path.startsWith("/p/") || path.startsWith("/reel/") || path.startsWith("/tv/"))) return true
        if ((host == "youtube.com" || host == "www.youtube.com") &&
            (path == "/watch" || path.startsWith("/shorts/") || path.startsWith("/live/"))) return true
        if (path.endsWith(".pdf", true) || path.endsWith(".mp4", true) || path.endsWith(".mp3", true) ||
            path.endsWith(".m3u8", true)) return true
        return when (language) {
            "en" -> ((u.host.endsWith("ntd.com") || u.host == "ntdtv.ca") && Regex("_\\d+\\.html$").containsMatchIn(path)) ||
                (u.host == "rumble.com" && Regex("/v[a-z0-9]+-[^/]+\\.html$").containsMatchIn(path))
            "zh-TW", "zh-CN" -> u.host.endsWith("ntdtv.com") &&
                Regex("/(b5|gb)/\\d{4}/\\d{2}/\\d{2}/a\\d+\\.html$").containsMatchIn(path)
            "ru" -> u.host == "ntdtv.ru" && Regex("/\\d{4,}-[^/]+$").containsMatchIn(path)
            "ja" -> u.host.endsWith("ntdtv.jp") &&
                (Regex("/\\d{4}/\\d{2}/\\d+/?$").containsMatchIn(path) || u.query.orEmpty().contains("p="))
            "sv" -> u.host.endsWith("ntdtv.se") && path.startsWith("/news/") && path.length > 7
            "es", "he" -> u.host == "rumble.com" && Regex("/v[a-z0-9]+-[^/]+\\.html$").containsMatchIn(path)
            "vi" -> u.host.endsWith("ntdvn.com") &&
                (Regex("/\\d{4}/\\d{2}/").containsMatchIn(path) || path.count { it == '-' } >= 2)
            else -> false
        }
    }

    private fun isPagination(value: String, label: String): Boolean {
        val u = runCatching { URL(value) }.getOrNull() ?: return false
        val path = u.path.lowercase(Locale.ROOT)
        val query = u.query.orEmpty().lowercase(Locale.ROOT)
        return path.contains("/page/") || path.endsWith("/vse-novosti") ||
            Regex("(^|&)(page|paged|offset|before)=\\d+").containsMatchIn(query) ||
            Regex("next|older|more|suivant|voir la suite|следующ|далее|下一页|更多|次のページ").containsMatchIn(label.lowercase(Locale.ROOT))
    }

    private fun allowedHost(value: String, language: String): Boolean {
        val host = runCatching { URL(value).host.lowercase(Locale.ROOT) }.getOrDefault("")
        if (host == "t.me" || host == "telegram.me" || host == "rumble.com" || host == "www.rumble.com" ||
            host == "facebook.com" || host == "www.facebook.com" || host == "x.com" || host == "twitter.com" ||
            host == "instagram.com" || host == "www.instagram.com" || host == "youtube.com" || host == "www.youtube.com") return true
        return when (language) {
            "en" -> host == "www.ntd.com" || host == "ntd.com" || host == "ntdtv.ca" || host == "www.ntdtv.ca"
            "zh-TW", "zh-CN" -> host == "www.ntdtv.com" || host == "ntdtv.com"
            "ru" -> host == "ntdtv.ru" || host == "www.ntdtv.ru"
            "ja" -> host == "www.ntdtv.jp" || host == "ntdtv.jp"
            "sv" -> host == "www.ntdtv.se" || host == "ntdtv.se"
            "vi" -> host == "www.ntdvn.com" || host == "ntdvn.com" || host == "www.ntdvn.net" || host == "ntdvn.net"
            "fr" -> host == "ntdtv.fr" || host == "www.ntdtv.fr"
            "ko" -> host == "www.ntdtv.kr" || host == "ntdtv.kr"
            "he" -> host == "ntdtv.co.il" || host == "www.ntdtv.co.il"
            "id" -> host == "ntdindonesia.com" || host == "www.ntdindonesia.com"
            "uk" -> host == "ntdtv.com.ua" || host == "www.ntdtv.com.ua"
            else -> false
        }
    }

    private fun resolveAgainst(base: String, value: String): String? = runCatching {
        val raw = value.trim()
        if (raw.isBlank() || raw.startsWith("javascript:", true) || raw.startsWith("mailto:", true)) return null
        URL(URL(base), raw).toString().takeIf { it.startsWith("https://") }?.substringBefore('#')
    }.getOrNull()

    private fun normalize(value: String): String? {
        val raw = value.trim()
        if (raw.isBlank() || raw.startsWith("javascript:", true) || raw.startsWith("mailto:", true)) return null
        val absolute = when {
            raw.startsWith("https://", true) || raw.startsWith("http://", true) -> raw
            raw.startsWith("//") -> "https:" + raw
            else -> return null
        }
        return absolute.substringBefore('#')
    }

    private fun fetchText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP " + c.responseCode)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36 ATLAS-OSINT")
            setRequestProperty("Accept", "application/rss+xml,application/atom+xml,application/json,text/html,application/xhtml+xml,*/*")
            setRequestProperty("Accept-Language", "zh, en;q=0.8, fr;q=0.7, ru;q=0.7, ja;q=0.7, ko;q=0.7")
        }

    private fun rendered(value: String): String =
        Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim()

    private fun clean(value: String): String =
        Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace(Regex("\\s+"), " ").trim().take(1200)

    private fun parseDate(value: String): Long {
        val patterns = listOf(
            "yyyy/MM/dd", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss",
            "yyyy年MM月dd日", "dd/MM/yyyy", "EEE, dd MMM yyyy HH:mm:ss Z"
        )
        val direct = Regex("(20\\d{2})[-/](\\d{1,2})[-/](\\d{1,2})").find(value)
        if (direct != null) {
            val date = direct.groupValues.drop(1).joinToString("-") { it.padStart(2, '0') }
            val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(date)?.time ?: 0L }.getOrDefault(0L)
            if (parsed > 0L) return parsed
        }
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US)
                format.timeZone = TimeZone.getTimeZone("UTC")
                val match = if (pattern == "EEE, dd MMM yyyy HH:mm:ss Z") value else value.take(19)
                val result = format.parse(match)?.time ?: 0L
                if (result > 0L) return result
            } catch (_: Exception) { }
        }
        return 0L
    }
}
