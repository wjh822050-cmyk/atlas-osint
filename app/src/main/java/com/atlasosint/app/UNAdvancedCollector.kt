package com.atlasosint.app

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object UNAdvancedCollector {
    const val OAI_SOURCE = "联合国数字图书馆·OAI-PMH公开记录"
    const val OAI_URL = "https://digitallibrary.un.org/oai2d"
    const val UNDATA_SOURCE = "联合国统计数据库·SDMX数据目录"
    const val UNDATA_URL = "https://data.un.org/ws/rest/dataflow/"

    val sources = listOf(
        OAI_SOURCE to OAI_URL,
        UNDATA_SOURCE to UNDATA_URL
    )

    fun fetch(sourceName: String, sourceUrl: String): List<UNPublicItem> {
        return when (sourceUrl) {
            OAI_URL -> fetchDigitalLibrary()
            UNDATA_URL -> fetchUNDataCatalog()
            else -> emptyList()
        }
    }

    /**
     * Uses the Digital Library's documented OAI-PMH endpoint.
     * Identify is queried first; only the openly advertised oai_dc format is used.
     * Incremental window is deliberately bounded to avoid an uncontrolled full-archive crawl.
     */
    private fun fetchDigitalLibrary(): List<UNPublicItem> {
        val identify = requestXml("$OAI_URL?verb=Identify")
        val prefixes = mutableSetOf<String>()
        val identifyParser = parser(identify)
        var event = identifyParser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(identifyParser.name) == "metadataPrefix") {
                prefixes.add(identifyParser.nextText().trim())
            }
            event = identifyParser.next()
        }
        if ("oai_dc" !in prefixes) {
            throw java.io.IOException("数字图书馆 OAI-PMH 未公布 oai_dc 元数据格式；已停止采集，避免猜测接口。")
        }

        val from = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(System.currentTimeMillis() - 60L * 24L * 60L * 60L * 1000L))
        val until = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val results = linkedMapOf<String, UNPublicItem>()
        var nextUrl = "$OAI_URL?verb=ListRecords&metadataPrefix=oai_dc&from=$from&until=$until"
        var page = 0
        while (nextUrl.isNotBlank() && page < 12) {
            page++
            val xml = requestXml(nextUrl)
            val p = parser(xml)
            var inRecord = false
            var title = ""
            var recordIdentifier = ""
            var publicIdentifier = ""
            var description = ""
            var dateText = ""
            var resumptionToken = ""
            var currentElement = ""
            event = p.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(p.name)
                        if (tag == "record") {
                            inRecord = true
                            title = ""
                            recordIdentifier = ""
                            publicIdentifier = ""
                            description = ""
                            dateText = ""
                        } else if (tag in setOf("title", "identifier", "date", "description", "resumptionToken")) {
                            currentElement = tag
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        val value = p.text.orEmpty().trim()
                        if (value.isNotBlank()) {
                            when {
                                inRecord && currentElement == "title" && title.isBlank() -> title = value
                                inRecord && currentElement == "identifier" -> {
                                    if (value.startsWith("oai:")) recordIdentifier = value
                                    else if (value.startsWith("http://") || value.startsWith("https://")) publicIdentifier = value
                                }
                                inRecord && currentElement == "date" && dateText.isBlank() -> dateText = value
                                inRecord && currentElement == "description" && description.isBlank() -> description = value
                                !inRecord && currentElement == "resumptionToken" -> resumptionToken += value
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = localName(p.name)
                        if (tag == "record") {
                            val numericId = Regex("(\\d+)$").find(recordIdentifier)?.groupValues?.get(1)
                            val link = when {
                                numericId != null -> "https://digitallibrary.un.org/record/$numericId"
                                publicIdentifier.startsWith("https://digitallibrary.un.org/") -> publicIdentifier
                                else -> ""
                            }
                            if (title.length >= 5 && link.isNotBlank()) {
                                val publishedAt = CentralNewsCollector.parseFlexibleDate(dateText)
                                results[link] = UNPublicItem(
                                    title = title.take(400),
                                    link = link,
                                    summary = description.take(700),
                                    publishedAt = publishedAt,
                                    hasPublishedTime = false
                                )
                            }
                            inRecord = false
                        }
                        if (tag == currentElement) currentElement = ""
                    }
                }
                event = p.next()
            }
            nextUrl = if (resumptionToken.isBlank()) "" else
                "$OAI_URL?verb=ListRecords&resumptionToken=" + encode(resumptionToken)
        }
        return results.values.toList()
    }

    /**
     * Reads the official UNdata SDMX dataflow registry as a catalogue of discoverable
     * statistical datasets. It does not pretend that every dataflow's observations have
     * been downloaded: each dataset needs its own DSD and dimension key.
     */
    private fun fetchUNDataCatalog(): List<UNPublicItem> {
        val xml = requestXml(UNDATA_URL, "application/vnd.sdmx.structure+xml;version=2.1, application/xml")
        val p = parser(xml)
        val results = linkedMapOf<String, UNPublicItem>()
        var inDataflow = false
        var dataflowId = ""
        var dataflowName = ""
        var currentElement = ""
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(p.name)
                    if (tag.equals("Dataflow", ignoreCase = true)) {
                        inDataflow = true
                        dataflowId = p.getAttributeValue(null, "id").orEmpty()
                        dataflowName = ""
                    } else if (inDataflow && tag == "Name") {
                        currentElement = "Name"
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (inDataflow && currentElement == "Name" && dataflowName.isBlank()) {
                        dataflowName = p.text.orEmpty().trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localName(p.name)
                    if (inDataflow && tag == "Dataflow") {
                        if (dataflowId.isNotBlank() && dataflowName.isNotBlank()) {
                            val link = "https://data.un.org/ws/rest/dataflow/${encode(dataflowId)}"
                            results[link] = UNPublicItem(
                                title = "UNdata 数据集：$dataflowName",
                                link = link,
                                summary = "官方 SDMX 数据流目录项；打开数据流可查看结构、维度和可用统计数据。",
                                publishedAt = 0L,
                                hasPublishedTime = false
                            )
                        }
                        inDataflow = false
                    }
                    if (tag == "Name") currentElement = ""
                }
            }
            event = p.next()
        }
        return results.values.toList()
    }

    private fun requestXml(url: String, accept: String = "application/xml, text/xml, */*"): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 25000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ATLAS-OSINT/0.37 Android")
        connection.setRequestProperty("Accept", accept)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("联合国公开接口 HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun parser(xml: String): XmlPullParser {
        return Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(xml.reader())
        }
    }

    private fun localName(name: String): String = name.substringAfter(':')

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8")
}
