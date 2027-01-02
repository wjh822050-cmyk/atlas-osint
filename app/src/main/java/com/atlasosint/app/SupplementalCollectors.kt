package com.atlasosint.app

import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal object SupplementalCollectors {
    private fun read(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 12000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.52 Android")
            setRequestProperty("Accept", "application/rss+xml,application/xml,application/json,text/csv,*/*")
        }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP " + code)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }

    fun fetchDvidsRelevantNews(): List<DataItem> {
        val feedUrl = "https://www.dvidshub.net/rss/news"
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(read(feedUrl)))
        val out = mutableListOf<DataItem>()
        val terms = listOf("taiwan", "indo-pacific", "indopacific", "japan", "philippines", "guam", "seventh fleet", "7th fleet", "pacific", "balikatan", "keen sword", "south china sea", "first island chain")
        var inItem = false
        var title = ""; var link = ""; var guid = ""; var description = ""; var pubDate = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "item") {
                        inItem = true
                        title = ""; link = ""; guid = ""; description = ""; pubDate = ""
                    } else if (inItem && tag in listOf("title", "link", "guid", "description", "pubdate")) {
                        val value = try { parser.nextText() } catch (_: Exception) { "" }
                        when (tag) {
                            "title" -> title = value
                            "link" -> link = value
                            "guid" -> guid = value
                            "description" -> description = value
                            "pubdate" -> pubDate = value
                        }
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name.equals("item", true)) {
                    val searchable = (title + " " + description).lowercase(Locale.ROOT)
                    if (title.isNotBlank() && terms.any { searchable.contains(it) }) {
                        val clean = description.replace(Regex("<[^>]*>"), " ").replace("&amp;", "&").trim()
                        val idSource = guid.ifBlank { link.ifBlank { title } }
                        out.add(DataItem(
                            "dvids:" + idSource.hashCode(), "美军公开动态 · " + title,
                            "三、外交与国际关系", "DVIDS / 美国国防部", link.ifBlank { feedUrl },
                            parseRssDate(pubDate), clean.take(1200).ifBlank { "DVIDS官方RSS条目；打开原文查看详情。" },
                            "官方公开新闻；关键词筛选印太相关线索，不代表实时兵力部署或独立核验事实"
                        ))
                    }
                    inItem = false
                }
            }
            event = parser.next()
        }
        if (out.isEmpty()) throw IllegalStateException("DVIDS RSS可访问，但最新条目没有命中印太/台海关键词；未用无关新闻填充时间线")
        return out.sortedByDescending { it.observedAt }.take(30)
    }

    fun fetchCisaIcsAdvisories(): List<DataItem> {
        val indexUrl = "https://raw.githubusercontent.com/cisagov/CSAF/develop/csaf_files/OT/white/changes.csv"
        val rows = read(indexUrl).lineSequence().mapNotNull { line ->
            val fields = line.trim().removePrefix("\uFEFF").split("\",\"").map { it.trim().trim('"') }
            if (fields.size >= 2 && fields[0].endsWith(".json")) fields.take(2) else null
        }.take(10).toList()
        if (rows.isEmpty()) throw IllegalStateException("CISA变更清单没有可解析的CSAF公告")
        val out = mutableListOf<DataItem>()
        rows.forEach { row ->
            val path = row[0]
            val jsonUrl = "https://raw.githubusercontent.com/cisagov/CSAF/develop/csaf_files/OT/white/" + path
            val root = JSONObject(read(jsonUrl))
            val document = root.optJSONObject("document") ?: JSONObject()
            val tracking = document.optJSONObject("tracking") ?: JSONObject()
            val title = document.optString("title", path.substringAfterLast('/').removeSuffix(".json"))
            val id = tracking.optString("id", path.substringAfterLast('/').removeSuffix(".json"))
            val date = tracking.optString("current_release_date", row[1])
            val notes = document.optJSONArray("notes")
            var sector = ""; var country = ""; var summary = ""
            if (notes != null) for (i in 0 until notes.length()) {
                val note = notes.optJSONObject(i) ?: continue
                val label = note.optString("title")
                when {
                    label.contains("sector", true) -> sector = note.optString("text")
                    label.contains("countries", true) -> country = note.optString("text")
                    label.contains("summary", true) -> summary = note.optString("text")
                }
            }
            val vulnerabilities = root.optJSONArray("vulnerabilities")
            val cves = mutableListOf<String>()
            var severity = ""
            if (vulnerabilities != null) for (i in 0 until vulnerabilities.length()) {
                val v = vulnerabilities.optJSONObject(i) ?: continue
                val cve = v.optString("cve")
                if (cve.isNotBlank()) cves.add(cve)
                val scores = v.optJSONArray("scores")
                if (scores != null && scores.length() > 0) {
                    val cvss = scores.optJSONObject(0)?.optJSONObject("cvss_v3")
                    if (cvss != null) severity = cvss.optString("baseSeverity") + " " + cvss.optString("baseScore")
                }
            }
            val detail = "公告编号：" + id + " · 发布日期：" + date +
                " · 受影响行业：" + sector.ifBlank { "公告未标明" } +
                " · 部署国家/地区：" + country.ifBlank { "公告未标明" } +
                " · 漏洞：" + cves.distinct().joinToString(", ").ifBlank { "未列出CVE" } +
                " · 严重性：" + severity.ifBlank { "未提供CVSS v3" } + " · " + summary.take(900)
            val webUrl = "https://www.cisa.gov/news-events/ics-advisories/" + id.lowercase(Locale.ROOT)
            out.add(DataItem(
                "cisa-ics:" + id, "关键基础设施漏洞公告 · " + title,
                "九、通信与网络基础设施", "CISA / ICS-CERT", webUrl, parseIsoDate(date), detail,
                "官方漏洞公告与暴露面基线；不是已发生攻击的证据，也不表示攻击针对台湾"
            ))
        }
        return out.sortedByDescending { it.observedAt }.take(10)
    }

    private fun parseRssDate(value: String): Long {
        val patterns = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss z", "EEE, dd MMM yyyy HH:mm Z")
        for (pattern in patterns) try {
            return SimpleDateFormat(pattern, Locale.US).apply { isLenient = true }.parse(value)?.time ?: 0L
        } catch (_: Exception) {}
        return 0L
    }

    private fun parseIsoDate(value: String): Long {
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (pattern in patterns) try {
            return SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(value)?.time ?: 0L
        } catch (_: Exception) {}
        return 0L
    }
}
