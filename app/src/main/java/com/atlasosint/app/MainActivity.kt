package com.atlasosint.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

internal data class DataItem(
    val id: String,
    val title: String,
    val domain: String,
    val source: String,
    val url: String,
    val observedAt: Long,
    val detail: String,
    val quality: String
)

class MainActivity : Activity() {
    private val pool = Executors.newFixedThreadPool(6)
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("taiwan_strait_data", MODE_PRIVATE) }
    private val items = LinkedHashMap<String, DataItem>()
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var refreshButton: Button
    private lateinit var timeline: LinearLayout
    private var refreshing = false
    private var newsFeedSummary = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF202A36.toInt()
        window.navigationBarColor = 0xFF202A36.toInt()
        loadSaved()
        target()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float = 13f, bold: Boolean = false, color: Int = 0xFF243447.toInt()) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(5), dp(4), dp(5))
        }

    private fun page() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(14))
        setBackgroundColor(0xFFF3F6F9.toInt())
    }

    private fun home() {
        root = page()
        root.addView(text("ATLAS OSINT", 23f, true))
        root.addView(text("目标驱动的公开数据搜集与核验", 12f, false, 0xFF738195.toInt()))
        root.addView(text("台海局势  ›", 21f, true, 0xFF145A86.toInt()).apply {
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setBackgroundColor(-1)
            setOnClickListener { target() }
        })
        root.addView(text("覆盖18个关联领域。只把有明确来源、观测时间和统计口径的数据作为事实记录。"))
        setContentView(root)
    }

    private fun target() {
        root = page()
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(text("‹  台海局势", 21f, true).apply { setOnClickListener { home() } }, LinearLayout.LayoutParams(0, dp(48), 1f))
        refreshButton = Button(this).apply {
            text = "手动刷新"
            isAllCaps = false
            setOnClickListener { refreshAll() }
        }
        bar.addView(refreshButton)
        root.addView(bar)
        status = text("数据保存在本机。打开应用后自动刷新一次；刷新时保留已有消息。")
        root.addView(status)
        root.addView(text("一、新闻消息时间线（${NewsFeedCatalog.feeds.size}个来源）", 16f, true))
        root.addView(text("RSS / Atom / 官方公开列表；自动去重、按发布时间倒序，点击消息可查看原文。", 11f, false, 0xFF66758A.toInt()))
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(timeline)
        root.addView(text("二、结构化观测数据", 16f, true))
        root.addView(text("只有实际解析出字段和值才进入数据时间线；HTTP 200 或网页响应本身不算数据。", 11f, false, 0xFF66758A.toInt()))
        root.addView(text("三、18个关联领域", 16f, true))
        TaiwanStraitCatalog.domains.forEach { domain ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setBackgroundColor(-1)
            }
            card.addView(text(domain.name, 14f, true))
            val detail = text(domain.indicators.joinToString(" · "), 11f, false, 0xFF536477.toInt())
            detail.visibility = android.view.View.GONE
            card.addView(detail)
            card.addView(text(domain.boundary, 10f, false, 0xFF738195.toInt()))
            card.setOnClickListener {
                detail.visibility = if (detail.visibility == android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE
            }
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        root.addView(text("四、公开数据源与接入边界", 16f, true))
        TaiwanStraitCatalog.sources.forEach { source ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(9), dp(6), dp(9), dp(6))
                setBackgroundColor(-1)
                setOnClickListener {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url))) } catch (_: Exception) {}
                }
            }
            card.addView(text(source.name, 12f, true))
            card.addView(text(source.domain + " · " + source.access + " · " + source.method, 10f, false, 0xFF356B91.toInt()))
            card.addView(text(source.note, 10f, false, 0xFF66758A.toInt()))
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
        }
        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
        renderTimeline()
        refreshAll()
    }

    private fun refreshAll() {
        if (refreshing) return
        refreshing = true
        refreshButton.isEnabled = false
        refreshButton.text = "刷新中…"
        val jobs = listOf<Pair<String, () -> List<DataItem>>>(
            "台海军事活动 CSV" to { fetchMilitaryCsv() },
            "NODASS 海洋观测" to { fetchNodassObservation() },
            "USGS 地震事件" to { fetchEarthquakes() },
            "台海海况模型" to { fetchMarineForecast() },
            "台湾商港船舶月度统计" to { fetchPortTraffic() },
            "天然气供需月统计" to { fetchCsvDataset("https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=135", "天然气供需月统计", "八、能源与关键资源", "台湾能源署", "energy-gas", "官方月度统计基线；不自动推断台海局势造成的变化") },
            "LNG进口来源月统计" to { fetchCsvDataset("https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=239", "LNG进口来源月统计", "八、能源与关键资源", "台湾能源署", "energy-lng", "官方月度来源国统计基线；不代表实时船舶到港") },
            "月发电量统计" to { fetchCsvDataset("https://www.moeaea.gov.tw/ECW/populace/opendata/wHandOpenData_File.ashx?set_id=171", "月发电量统计", "八、能源与关键资源", "台湾能源署", "energy-power", "官方月度发电统计基线；不自动归因于台海局势") },
            "美国国防部公开动态（DVIDS）" to { SupplementalCollectors.fetchDvidsRelevantNews() },
            "关键基础设施网络安全公告（CISA ICS）" to { SupplementalCollectors.fetchCisaIcsAdvisories() },
            "日本防卫省舰机轨迹" to { ReporterCollectors.fetchJapanTracks() },
            "中国已识别船舶 AIS 轨迹" to { ReporterCollectors.fetchChineseVesselTracks() },
            "海底电缆附近船舶轨迹" to { ReporterCollectors.fetchCableVesselTracks() },
            "Sentinel-2 未匹配 AIS 船舶检测" to { ReporterCollectors.fetchDarkVesselDetections() },
            "新闻消息（${NewsFeedCatalog.feeds.size}个来源）" to {
                val result = NewsFeedCollector.collect { batch, completed, total, found, failed ->
                    if (batch.isNotEmpty()) {
                        synchronized(items) {
                            batch.forEach { incoming ->
                                val existing = items[incoming.id]
                                items[incoming.id] = if (existing != null && existing.domain == "新闻资讯") {
                                    existing.copy(source = (existing.source.split(" · ") + incoming.source.split(" · ")).distinct().joinToString(" · "))
                                } else incoming
                            }
                            trimAndSave()
                        }
                    }
                    ui.post {
                        if (!isFinishing) {
                            status.text = "新闻来源刷新 $completed/$total · 已发现 $found 条 · 暂不可用 $failed 个来源"
                            if (completed % 5 == 0 || completed == total) renderTimeline()
                        }
                    }
                }
                newsFeedSummary = "新闻来源成功 ${result.successfulFeeds}/${NewsFeedCatalog.feeds.size}，失败 ${result.failedFeeds}"
                if (result.failureSamples.isNotEmpty()) {
                    newsFeedSummary += "（" + result.failureSamples.take(3).joinToString("；") + "）"
                }
                result.items
            }
        )
        val done = AtomicInteger(0)
        val failures = java.util.Collections.synchronizedList(mutableListOf<String>())
        status.text = "正在刷新新闻来源和 " + (jobs.size - 1) + " 组结构化数据…"
        jobs.forEach { job ->
            pool.execute {
                try {
                    val found = job.second()
                    synchronized(items) {
                        found.forEach { items[it.id] = it }
                        trimAndSave()
                    }
                } catch (e: Exception) {
                    failures.add(job.first + "：" + (e.message ?: "采集或解析失败"))
                }
                val count = done.incrementAndGet()
                ui.post {
                    if (!isFinishing) {
                        status.text = "刷新进度 $count/" + jobs.size + " · 已保存 " + synchronized(items) { items.size } + " 条结构化记录"
                        renderTimeline()
                        if (count == jobs.size) {
                            refreshing = false
                            refreshButton.isEnabled = true
                            refreshButton.text = "手动刷新"
                            status.text = "刷新完成 · 本机保存 " + synchronized(items) { items.size } + " 条 · " + newsFeedSummary +
                                if (failures.isEmpty()) "" else " · 结构化数据异常：" + failures.joinToString("；")
                        }
                    }
                }
            }
        }
    }

    private fun connection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 15000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.49 Android")
            setRequestProperty("Accept", "application/json,text/csv,text/plain,*/*")
        }

    private fun read(url: String): String {
        val c = connection(url)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun fetchMilitaryCsv(): List<DataItem> {
        val sourceUrl = "https://taiwanstraitwatch.org/data/daily.csv"
        val csv = read(sourceUrl)
        val rows = parseCsv(csv)
        if (rows.size < 2) throw IllegalStateException("CSV没有有效数据行")
        val header = rows.first().map { it.trim().removePrefix("\uFEFF").lowercase(Locale.ROOT).replace(" ", "_") }
        fun value(row: List<String>, vararg keys: String): String {
            val index = header.indexOfFirst { h -> keys.any { h.contains(it) } }
            return if (index >= 0 && index < row.size) row[index].trim() else ""
        }
        val out = mutableListOf<DataItem>()
        rows.drop(1).takeLast(90).forEach { row ->
            val date = value(row, "report_date", "date")
            val aircraft = value(row, "aircraft_sorties", "pla_aircraft", "aircraft")
            val median = value(row, "median_line", "adiz", "crossed")
            val ships = value(row, "navy_ships", "pla_navy", "navy")
            val official = value(row, "official_ships", "official")
            if (date.isBlank() || listOf(aircraft, median, ships, official).all { it.isBlank() }) return@forEach
            val original = value(row, "mnd_report_url", "source_url", "url")
            val link = original.ifBlank { "https://www.mnd.gov.tw/English/Publication.aspx" }
            val detail = "报告日期：$date · 军机架次：${aircraft.ifBlank { "未提供" }} · 越线/进入ADIZ：${median.ifBlank { "未提供" }} · 海军舰艇：${ships.ifBlank { "未提供" }} · 公务船：${official.ifBlank { "未提供" }}。数据由 Taiwan Strait Watch 根据台湾防务部门通报结构化整理。"
            out.add(DataItem("mnd:$date", "台海周边军事活动 · $date", "一、军事与安全", "Taiwan Strait Watch / 台湾防务部门", link, parseDate(date), detail, "二次结构化；原始事实来源为台湾防务部门每日通报"))
        }
        if (out.isEmpty()) throw IllegalStateException("CSV字段名或数据结构与预期不符；未将原始文本伪装成数据")
        return out
    }

    private fun parseCsv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '"' && quoted && i + 1 < input.length && input[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> { row.add(cell.toString()); cell.setLength(0) }
                (ch == '\n' || ch == '\r') && !quoted -> {
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row.toList())
                    row.clear()
                    if (ch == '\r' && i + 1 < input.length && input[i + 1] == '\n') i++
                }
                else -> cell.append(ch)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row.toList())
        return rows
    }

    private fun fetchNodassObservation(): List<DataItem> {
        val directoryUrl = "https://nodass.namr.gov.tw/noapi/namr/v1/obs/stations/CWA"
        val stations = JSONArray(read(directoryUrl))
        val candidates = mutableListOf<JSONObject>()
        for (i in 0 until stations.length()) {
            val station = stations.optJSONObject(i) ?: continue
            val lat = station.optDouble("CenterLatitude", Double.NaN)
            val lon = station.optDouble("CenterLongitude", Double.NaN)
            val type = station.optString("StationTypeID")
            if (!lat.isNaN() && !lon.isNaN() && lat in 22.5..26.5 && lon in 119.3..121.0 && type in listOf("FB", "TG")) {
                candidates.add(station)
            }
        }
        val selected = candidates.sortedBy {
            kotlin.math.abs(it.optDouble("CenterLatitude") - 24.0) +
                kotlin.math.abs(it.optDouble("CenterLongitude") - 120.0)
        }.take(4)
        if (selected.isEmpty()) throw IllegalStateException("NODASS没有返回台海范围内的观测站")
        val taiwanDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT+08:00") }
        val out = mutableListOf<DataItem>()
        selected.forEach { station ->
            val latest = station.optString("LatestDate")
            val access = station.optString("AccessURL")
            if (latest.isBlank() || access.isBlank()) return@forEach
            val latestTime = parseDate(latest)
            val startDate = taiwanDate.format(Date((latestTime - 86400000L).coerceAtLeast(0L)))
            val dataUrl = access.trimEnd('/') + "?date1=$startDate&date2=$latest"
            val records = JSONArray(read(dataUrl))
            for (i in 0 until records.length()) {
                val o = records.optJSONObject(i) ?: continue
                val time = o.optString("DateTime", o.optString("time"))
                val fields = listOf(
                    "风速" to "Wind_Speed", "阵风" to "Wind_Gust_Speed",
                    "有效浪高" to "Wave_Height_Significant", "浪向" to "Wave_Main_Direction",
                    "海温" to "Sea_Temperature", "潮位" to "Tide_Height",
                    "流速" to "Current_Speed", "流向" to "Current_Direction"
                ).mapNotNull { (label, key) ->
                    if (!o.isNull(key)) "$label：${o.opt(key)}" else null
                }
                if (fields.isEmpty()) continue
                val stationId = station.optString("StationID")
                val stationName = station.optString("StationNameLocal", station.optString("StationName"))
                val id = "nodass:$stationId:$time"
                val staleDays = ((System.currentTimeMillis() - latestTime) / 86400000L).coerceAtLeast(0L)
                val quality = if (staleDays > 7L) "历史观测基线；站点目录最新日期为 $latest，不代表实时海况" else "公开站点观测；以站点、实测时间和字段为准"
                val detail = "观测站：$stationName ($stationId) · 观测时间：$time · " +
                    fields.joinToString(" · ") + " · 位置：${o.optString("CenterLatitude")}, ${o.optString("CenterLongitude")}"
                out.add(DataItem(id, "海洋观测 · $stationName · $time", "十六、海洋、气象与自然环境", "NODASS / 台湾气象部门观测站", dataUrl, parseDate(time), detail, quality))
            }
        }
        if (out.isEmpty()) throw IllegalStateException("台海范围内的观测站在其最新可用日期没有返回有效记录")
        return out
    }

    private fun readCsv(url: String): String {
        val c = connection(url)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val bytes = c.inputStream.use { it.readBytes() }
            var value = String(bytes, Charsets.UTF_8)
            if (value.count { it == '\uFFFD' } > 2) value = String(bytes, Charset.forName("Big5"))
            return value
        } finally { c.disconnect() }
    }

    private fun fetchCsvDataset(
        url: String,
        label: String,
        domain: String,
        source: String,
        idPrefix: String,
        quality: String
    ): List<DataItem> {
        val rows = parseCsv(readCsv(url))
        if (rows.size < 2) throw IllegalStateException("$label：CSV没有有效数据行")
        val header = rows.first().mapIndexed { index, value ->
            value.trim().removePrefix("\uFEFF").ifBlank { "字段${index + 1}" }
        }
        val out = mutableListOf<DataItem>()
        rows.drop(1).takeLast(120).forEach { row ->
            val pairs = header.indices.mapNotNull { index ->
                val value = row.getOrNull(index)?.trim().orEmpty()
                if (value.isBlank() || value == "NA" || value == "null") null else header[index] to value
            }
            if (pairs.size < 2) return@forEach
            val period = pairs.firstOrNull { (key, _) ->
                val k = key.lowercase(Locale.ROOT)
                k.contains("date") || k.contains("time") || k.contains("year") ||
                    k.contains("month") || key.contains("日期") || key.contains("年月") ||
                    key.contains("年度") || key.contains("月份") || key.contains("時間")
            }?.second.orEmpty()
            val observed = parseDate(period)
            val detail = pairs.joinToString(" · ") { "${it.first}：${it.second}" }
            val rowKey = row.joinToString("|")
            val title = label + if (period.isNotBlank()) " · $period" else ""
            out.add(DataItem("$idPrefix:${rowKey.hashCode()}", title, domain, source, url, observed, detail, quality))
        }
        if (out.isEmpty()) throw IllegalStateException("$label：CSV未解析出有效统计行")
        return out
    }

    private fun fetchEarthquakes(): List<DataItem> {
        val url = "https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&starttime=" +
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 7L * 86400000)) +
            "&minlatitude=20&maxlatitude=28&minlongitude=115&maxlongitude=130&orderby=time&limit=50"
        val root = JSONObject(read(url))
        val features = root.optJSONArray("features") ?: JSONArray()
        val out = mutableListOf<DataItem>()
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val p = f.optJSONObject("properties") ?: continue
            val g = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            if (g.length() < 3) continue
            val time = p.optLong("time")
            val place = p.optString("place")
            val mag = p.opt("mag")?.toString() ?: "未知"
            val lon = g.optDouble(0)
            val lat = g.optDouble(1)
            val depth = g.optDouble(2)
            val id = "usgs:" + f.optString("id")
            out.add(DataItem(id, "地震事件 · M$mag · $place", "十六、海洋、气象与自然环境", "USGS", p.optString("url"), time, "震中：$lat, $lon · 深度：$depth km · USGS事件时间：${formatTime(time)}。仅作为自然环境观测，不自动判定为台海局势事件。", "USGS公开地震目录；以事件页为原始记录"))
        }
        return out
    }

    private fun fetchPortTraffic(): List<DataItem> {
        val url = "https://imarine.motcmpb.gov.tw/api/opendata/ship/m"
        val body = read(url).trim()
        val rows = if (body.startsWith("[")) {
            JSONArray(body)
        } else {
            val obj = JSONObject(body)
            obj.optJSONArray("data") ?: obj.optJSONArray("result") ?: obj.optJSONArray("records")
                ?: throw IllegalStateException("港口API没有返回data/result/records数组")
        }
        val out = mutableListOf<DataItem>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val keys = row.keys()
            val values = mutableListOf<String>()
            var year = ""
            var month = ""
            var port = ""
            var shipType = ""
            while (keys.hasNext()) {
                val key = keys.next()
                val value = row.opt(key)
                if (value == null || value == JSONObject.NULL) continue
                val rendered = value.toString()
                if (rendered.isBlank() || rendered == "null") continue
                values.add("$key：$rendered")
                val k = key.lowercase(Locale.ROOT)
                if (year.isBlank() && (k == "year" || k.contains("年份"))) year = rendered
                if (month.isBlank() && (k == "month" || k.contains("月份"))) month = rendered
                if (port.isBlank() && (k.contains("taiwan_port") || k.contains("port_name") || k.contains("港口"))) port = rendered
                if (shipType.isBlank() && (k.contains("ship_type") || k.contains("vessel_type") || k.contains("船舶種類") || k.contains("船種"))) shipType = rendered
            }
            if (values.isEmpty()) continue
            val period = listOf(year, month).filter { it.isNotBlank() }.joinToString("-")
            val title = "台湾商港船舶进出统计" + if (period.isNotBlank()) " · $period" else ""
            val id = "port:" + row.toString().hashCode()
            val time = if (year.length == 4 && month.isNotBlank()) parseDate("$year-${month.padStart(2, '0')}-01") else 0L
            val detail = listOf("港口：$port", "船型：$shipType").filter { it.substringAfter("：").isNotBlank() }.joinToString(" · ") +
                if (values.isNotEmpty()) " · " + values.joinToString(" · ") else ""
            out.add(DataItem(id, title, "四、海上交通与航运", "台湾交通部门航港局 iMarine", url, time, detail, "官方开放月度/不定期统计；不是实时AIS轨迹"))
        }
        if (out.isEmpty()) throw IllegalStateException("港口API没有返回可解析的统计记录")
        return out.take(200)
    }

    private fun fetchMarineForecast(): List<DataItem> {
        val url = "https://marine-api.open-meteo.com/v1/marine?latitude=24&longitude=120.5&hourly=wave_height,wave_direction,wave_period&forecast_days=1&timezone=Asia%2FTaipei"
        val root = JSONObject(read(url))
        val hourly = root.optJSONObject("hourly") ?: throw IllegalStateException("缺少hourly数据")
        val times = hourly.optJSONArray("time") ?: JSONArray()
        val heights = hourly.optJSONArray("wave_height") ?: JSONArray()
        val directions = hourly.optJSONArray("wave_direction") ?: JSONArray()
        val periods = hourly.optJSONArray("wave_period") ?: JSONArray()
        val out = mutableListOf<DataItem>()
        val count = minOf(times.length(), heights.length(), directions.length(), periods.length(), 24)
        for (i in 0 until count) {
            val time = times.optString(i)
            if (heights.isNull(i) && directions.isNull(i) && periods.isNull(i)) continue
            val detail = "预测时间：$time · 有效波高：${heights.opt(i)} m · 波向：${directions.opt(i)}° · 波周期：${periods.opt(i)} s · 网格：24.0°N, 120.5°E"
            out.add(DataItem("marine:$time", "台海海况模型预报 · $time", "十六、海洋、气象与自然环境", "Open-Meteo Marine", url, parseDate(time), detail, "数值天气/海洋模型预报；不是浮标实测值"))
        }
        if (out.isEmpty()) throw IllegalStateException("海况接口没有返回有效数值")
        return out
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy/MM/dd", "yyyy/MM", "yyyy-MM", "yyyy年MM月", "yyyy-MM-dd")
        for (pattern in patterns) try {
            return SimpleDateFormat(pattern, Locale.US).apply { isLenient = true; timeZone = TimeZone.getTimeZone("GMT") }.parse(value)?.time ?: 0L
        } catch (_: Exception) {}
        return 0L
    }

    private fun formatTime(time: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(time))

    private fun loadSaved() {
        try {
            val array = JSONArray(prefs.getString("items", "[]"))
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val item = DataItem(
                    o.optString("id"), o.optString("title"), o.optString("domain"),
                    o.optString("source"), o.optString("url"), o.optLong("observedAt"),
                    o.optString("detail"), o.optString("quality")
                )
                val keepItem = item.id.isNotBlank() && (
                    item.domain != "新闻资讯" ||
                    (NewsFeedCatalog.isCurrentFeedSource(item.source) &&
                        NewsFeedCatalog.isTaiwanStraitRelated(item.title, item.detail))
                )
                if (keepItem) items[item.id] = item
            }
        } catch (_: Exception) {}
        // Drop cached items from removed feeds and unrelated historical news.
        trimAndSave()
    }

    private fun trimAndSave() {
        val sorted = items.values.sortedByDescending { it.observedAt }.take(800)
        items.clear()
        sorted.forEach { items[it.id] = it }
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("title", item.title); put("domain", item.domain)
                put("source", item.source); put("url", item.url); put("observedAt", item.observedAt)
                put("detail", item.detail); put("quality", item.quality)
            })
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    private fun renderTimeline() {
        if (!::timeline.isInitialized) return
        timeline.removeAllViews()
        val snapshot = synchronized(items) { items.values.sortedByDescending { it.observedAt }.take(250) }
        if (snapshot.isEmpty()) {
            timeline.addView(text("暂无已解析数据。点击刷新后，失败的接口会显示具体原因。", 11f, false, 0xFF738195.toInt()))
            return
        }
        snapshot.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setBackgroundColor(-1)
                setOnClickListener {
                    if (item.url.startsWith("http")) try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) } catch (_: Exception) {}
                }
            }
            card.addView(text(item.title, 13f, true))
            card.addView(text(item.domain + " · " + item.source, 10f, false, 0xFF356B91.toInt()))
            card.addView(text(if (item.observedAt > 0) formatTime(item.observedAt) else "来源未提供统一时间", 10f, false, 0xFF738195.toInt()))
            card.addView(text(item.detail, 11f))
            card.addView(text("数据性质：${item.quality}", 10f, false, 0xFF66758A.toInt()))
            timeline.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }
}
