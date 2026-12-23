package com.atlasosint.app

import android.content.Context
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class ReutersItem(
    val id: String,
    val language: String,
    val edition: String,
    val section: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)

data class ReutersRefreshResult(
    val success: Boolean,
    val added: Int,
    val feedsSucceeded: Int,
    val feedsFailed: Int,
    val message: String
)

/**
 * Public Reuters discovery only. Reuters' complete 12-language newswire,
 * authenticated RSS and Reuters Connect delivery are licensed services;
 * this repository indexes publicly accessible Reuters.com material through
 * Google News RSS and never attempts to bypass access controls.
 */
object ReutersFeedRepository {
    private const val PREFS = "reuters_public_sources"
    private const val ITEMS = "items"
    private const val MAX_ITEMS = 30000
    private const val CONNECT_TIMEOUT = 10000
    private const val READ_TIMEOUT = 18000

    private data class Edition(val language: String, val label: String, val hl: String, val gl: String, val ceid: String)
    private data class Feed(val edition: Edition, val section: String, val query: String)

    // Reuters Agency publicly describes 12 news languages. Chinese has separate
    // simplified/traditional market editions where Google News exposes them.
    private val editions = listOf(
        Edition("en", "English", "en-US", "US", "US:en"),
        Edition("ar", "العربية", "ar", "AE", "AE:ar"),
        Edition("pt", "Português", "pt-BR", "BR", "BR:pt-419"),
        Edition("fr", "Français", "fr-FR", "FR", "FR:fr"),
        Edition("de", "Deutsch", "de-DE", "DE", "DE:de"),
        Edition("it", "Italiano", "it-IT", "IT", "IT:it"),
        Edition("ja", "日本語", "ja-JP", "JP", "JP:ja"),
        Edition("es", "Español", "es-ES", "ES", "ES:es"),
        Edition("ru", "Русский", "ru-RU", "RU", "RU:ru"),
        Edition("tr", "Türkçe", "tr-TR", "TR", "TR:tr"),
        Edition("ko", "한국어", "ko-KR", "KR", "KR:ko"),
        Edition("zh-CN", "简体中文", "zh-CN", "CN", "CN:zh-Hans"),
        Edition("zh-TW", "繁體中文", "zh-TW", "TW", "TW:zh-Hant")
    )

    private val feeds: List<Feed> = editions.flatMap { edition ->
        listOf(
            Feed(edition, "全部公开报道", "site:reuters.com"),
            Feed(edition, "调查、事实核查、图表、图片、视频与播客",
                "site:reuters.com (investigates OR \"fact check\" OR graphics OR pictures OR video OR podcasts OR interactives OR Breakingviews)")
        )
    }

    private val lock = Any()

    fun readSaved(context: Context): List<ReutersItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                ReutersItem(item.optString("id"), item.optString("language"), item.optString("edition"),
                    item.optString("section"), item.optString("title"), item.optString("link"),
                    item.optString("description"), item.optLong("publishedAt"))
            }.sortedWith(compareByDescending<ReutersItem> { it.publishedAt > 0L }.thenByDescending { it.publishedAt })
        }.getOrDefault(emptyList())
    }

    fun refresh(context: Context): ReutersRefreshResult = synchronized(lock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = readSaved(context)
        val merged = LinkedHashMap<String, ReutersItem>()
        old.forEach { merged.putIfAbsent(it.id, it) }

        val executor = Executors.newFixedThreadPool(4)
        val results = try {
            executor.invokeAll(feeds.map { feed -> Callable { runCatching { fetchFeed(feed) } } })
                .map { it.get() }
        } finally {
            executor.shutdown()
        }

        var succeeded = 0
        var failed = 0
        results.forEach { result ->
            result.onSuccess { items ->
                succeeded++
                items.forEach { merged.putIfAbsent(it.id, it) }
            }.onFailure { failed++ }
        }

        val sorted = merged.values.distinctBy { it.link.ifBlank { it.id } }
            .sortedWith(compareByDescending<ReutersItem> { it.publishedAt > 0L }.thenByDescending { it.publishedAt })
            .take(MAX_ITEMS)
        val saved = JSONArray()
        sorted.forEach { item ->
            saved.put(JSONObject().apply {
                put("id", item.id); put("language", item.language); put("edition", item.edition)
                put("section", item.section); put("title", item.title); put("link", item.link)
                put("description", item.description); put("publishedAt", item.publishedAt)
            })
        }
        prefs.edit().putString(ITEMS, saved.toString()).apply()

        val added = sorted.count { item -> old.none { it.id == item.id } }
        val languageCount = sorted.map { it.language }.distinct().size
        val message = when {
            failed == 0 -> "路透社公开索引刷新完成"
            succeeded > 0 -> "路透社部分公开索引已刷新，失败栏目下次重试"
            else -> "路透社本次刷新失败，已保留本地历史"
        }
        ReutersRefreshResult(succeeded > 0, added, succeeded, failed,
            "$message（覆盖 $languageCount 种语言索引）")
    }

    private fun fetchFeed(feed: Feed): List<ReutersItem> {
        val query = URLEncoder.encode(feed.query, "UTF-8")
        val url = "https://news.google.com/rss/search?q=$query&hl=${feed.edition.hl}&gl=${feed.edition.gl}&ceid=${feed.edition.ceid}"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = CONNECT_TIMEOUT; readTimeout = READ_TIMEOUT
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/1.0")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val parser = Xml.newPullParser()
            parser.setInput(connection.inputStream, "UTF-8")
            val output = mutableListOf<ReutersItem>()
            var inItem = false
            var tag = ""
            var title = ""; var link = ""; var description = ""; var date = ""; var publisher = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                        if (tag == "item" || tag == "entry") {
                            inItem = true; title = ""; link = ""; description = ""; date = ""; publisher = ""
                        } else if (inItem && tag == "link") {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) link = href
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                        when (tag) {
                            "title" -> title += parser.text.orEmpty()
                            "link" -> link += parser.text.orEmpty()
                            "description", "summary", "content" -> description += parser.text.orEmpty()
                            "pubdate", "published", "updated" -> date += parser.text.orEmpty()
                            "source" -> publisher += parser.text.orEmpty()
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name.equals("item", true) || parser.name.equals("entry", true)) {
                        val cleanTitle = clean(title)
                        val cleanLink = link.trim()
                        if (cleanTitle.isNotBlank() && cleanLink.startsWith("https://") &&
                            (publisher.contains("Reuters", ignoreCase = true) || cleanLink.contains("reuters.com", ignoreCase = true))) {
                            val canonical = cleanLink.substringBefore('#')
                            output.add(ReutersItem(canonical, feed.edition.language, feed.edition.label,
                                feed.section, cleanTitle, canonical, clean(description).take(1600), parseDate(date)))
                        }
                        inItem = false
                    }
                }
                event = parser.next()
            }
            return output.distinctBy { it.link }
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(value: String): String =
        android.text.Html.fromHtml(value, android.text.Html.FROM_HTML_MODE_COMPACT)
            .toString().replace(Regex("\\s+"), " ").trim()

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        try { return Instant.parse(value).toEpochMilli() } catch (_: DateTimeParseException) {}
        try { return OffsetDateTime.parse(value).toInstant().toEpochMilli() } catch (_: DateTimeParseException) {}
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ssXXX")) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                return format.parse(value)?.time ?: continue
            } catch (_: Exception) {}
        }
        return 0L
    }
}
