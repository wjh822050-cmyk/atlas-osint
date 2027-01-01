package com.atlasosint.app

import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

private const val REPOSITORY_JIMU_API_URL = "https://yth.ctdsb.net/amc/client/listContentByColumn"

/** One shared collector used by both the news timeline and target-driven research. */
internal object FeedRepository {
    fun downloadAndParse(feed: NewsFeed): List<NewsItem> {
        if (feed.url == REPOSITORY_JIMU_API_URL) return downloadJimuNews(feed.name)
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

    fun parseRss(input: InputStream, sourceName: String): List<NewsItem> {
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

    fun downloadJimuNews(sourceName: String): List<NewsItem> {
        val requestTime = System.currentTimeMillis()
        val firstHash = md5("hbrb-app-amc\$" + requestTime)
        val token = md5("h5Client-id\$" + firstHash + "\$" + requestTime)
        val body = "focusNo=5&publishFlag=1&pageNo=1&pageSize=20&column=1476"
        val connection = (URL(REPOSITORY_JIMU_API_URL).openConnection() as HttpURLConnection).apply {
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

    fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
    }

    fun parseDate(value: String): Long {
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
}
