package com.atlasosint.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Public GeoJSON datasets published by The Reporter, Taiwan.
 * AIS and satellite detections are treated as observations, never as proof of intent.
 */
internal object ReporterCollectors {
    private const val BASE = "https://pla-tracker.twreporter.org/api/v1/"

    private fun read(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 15000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.53 Android")
            setRequestProperty("Accept", "application/json,application/geo+json,*/*")
        }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP " + code + " · " + url)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }

    fun fetchJapanTracks(): List<DataItem> {
        val indexUrl = BASE + "japan/days.json"
        val days = JSONArray(read(indexUrl))
        val candidates = mutableListOf<Pair<String, String>>()
        for (i in 0 until days.length()) {
            val row = days.optJSONObject(i) ?: continue
            val date = row.optString("date")
            val file = row.optString("file")
            val bounds = row.optJSONObject("bounds") ?: JSONObject()
            val west = bounds.optDouble("west", Double.NaN)
            val east = bounds.optDouble("east", Double.NaN)
            val south = bounds.optDouble("south", Double.NaN)
            val north = bounds.optDouble("north", Double.NaN)
            val overlaps = !west.isNaN() && west <= 140.0 && east >= 115.0 && south <= 40.0 && north >= 18.0
            if (date.isNotBlank() && file.isNotBlank() && row.optInt("tracks") > 0 && overlaps) {
                candidates.add(date to file)
            }
        }
        val out = mutableListOf<DataItem>()
        candidates.sortedByDescending { it.first }.take(3).forEach { (date, file) ->
            val url = BASE + "japan/" + file
            val features = JSONObject(read(url)).optJSONArray("features") ?: JSONArray()
            if (features.length() == 0) return@forEach
            val reportIds = mutableListOf<String>()
            val dayRow = (0 until days.length()).mapNotNull { days.optJSONObject(it) }.firstOrNull { it.optString("date") == date }
            val reports = dayRow?.optJSONArray("reports")
            if (reports != null) for (i in 0 until reports.length()) reportIds.add(reports.optString(i))
            val sample = sampleProperties(features, 3)
            val detail = "日本统合幕僚监部公开报告经 The Reporter 结构化处理 · 轨迹要素：" + features.length() +
                " · 报告编号：" + reportIds.joinToString(", ").ifBlank { "未提供" } +
                " · " + ageLabel(date) + " · 样本：" + sample
            out.add(DataItem(
                "reporter-japan:" + date, "日本防卫省公开舰机轨迹 · " + date,
                "一、军事与安全", "The Reporter / 日本防卫省统合幕僚监部", url,
                parseDate(date), detail,
                "历史公开报告的二次地理结构化档案；当前索引最新日期以记录为准，不是实时全量轨迹"
            ))
        }
        if (out.isEmpty()) throw IllegalStateException("日本防卫省轨迹目录可访问，但台海相关范围没有可解析的最新轨迹")
        return out
    }

    fun fetchChineseVesselTracks(): List<DataItem> {
        val index = JSONObject(read(BASE + "ships/index.json"))
        val files = index.optJSONArray("files") ?: JSONArray()
        val candidates = mutableListOf<Triple<String, String, String>>()
        for (i in 0 until files.length()) {
            val row = files.optJSONObject(i) ?: continue
            val href = row.optString("href")
            val date = Regex("days/(\\d{4}-\\d{2}-\\d{2})/").find(href)?.groupValues?.getOrNull(1) ?: continue
            if (!href.endsWith(".geojson")) continue
            val group = href.substringAfterLast('/').removeSuffix(".geojson")
            if (group in listOf("china-coast-guard", "china-law-enforcement", "china-research", "china-civilian-vessels-in-drills")) {
                candidates.add(Triple(date, group, href))
            }
        }
        val latestDate = candidates.maxOfOrNull { it.first } ?: throw IllegalStateException("船舶目录没有可用日期")
        val out = mutableListOf<DataItem>()
        candidates.filter { it.first == latestDate }.forEach { (_, group, href) ->
            val url = BASE + "ships/" + href
            val features = JSONObject(read(url)).optJSONArray("features") ?: JSONArray()
            if (features.length() == 0) return@forEach
            val label = when (group) {
                "china-coast-guard" -> "中国海警"
                "china-law-enforcement" -> "中国海上执法船"
                "china-research" -> "中国科研船"
                else -> "曾参与解放军演习的中国民用船"
            }
            out.add(DataItem(
                "reporter-ships:" + latestDate + ":" + group, label + " AIS 航迹 · " + latestDate,
                "四、海上交通与航运", "The Reporter / AIS", url, parseDate(latestDate),
                "索引最新可用日期：" + latestDate + " · " + ageLabel(latestDate) +
                    " · 轨迹要素：" + features.length() + " · 船舶样本：" + sampleProperties(features, 4),
                "按公开索引可用日期提供的历史 AIS 轨迹；不是全台海 AIS，也不能仅凭身份标签推断海上民兵关系"
            ))
        }
        if (out.isEmpty()) throw IllegalStateException("船舶目录有日期，但最新日期没有返回可解析轨迹")
        return out
    }

    fun fetchCableVesselTracks(): List<DataItem> {
        val index = JSONObject(read(BASE + "submarinecable-ships/index.json"))
        val files = index.optJSONArray("files") ?: JSONArray()
        val candidates = mutableListOf<Pair<String, String>>()
        for (i in 0 until files.length()) {
            val href = files.optJSONObject(i)?.optString("href").orEmpty()
            val date = Regex("days/(\\d{4}-\\d{2}-\\d{2})/").find(href)?.groupValues?.getOrNull(1) ?: continue
            if (href.endsWith("/ships.geojson")) candidates.add(date to href)
        }
        val latest = candidates.maxByOrNull { it.first } ?: throw IllegalStateException("海缆船舶目录没有可用日期")
        val url = BASE + "submarinecable-ships/" + latest.second
        val features = JSONObject(read(url)).optJSONArray("features") ?: JSONArray()
        if (features.length() == 0) throw IllegalStateException("海缆附近船舶最新日期没有轨迹要素")
        return listOf(DataItem(
            "reporter-cables:" + latest.first, "海底电缆附近低速徘徊船舶 · " + latest.first,
            "九、通信与网络基础设施", "The Reporter / AIS", url, parseDate(latest.first),
            "索引最新可用日期：" + latest.first + " · " + ageLabel(latest.first) +
                " · 符合筛选规则的船舶轨迹数：" + features.length() + " · 船舶样本：" + sampleProperties(features, 5),
            "按公开索引可用日期提供的历史 AIS 二次分析；船舶在海缆1公里范围内低速停留不等于破坏或蓄意行为"
        ))
    }

    fun fetchDarkVesselDetections(): List<DataItem> {
        val index = JSONObject(read(BASE + "darkships/index.json"))
        val files = index.optJSONArray("files") ?: JSONArray()
        val candidates = mutableListOf<Pair<String, String>>()
        for (i in 0 until files.length()) {
            val href = files.optJSONObject(i)?.optString("href").orEmpty()
            val date = Regex("days/(\\d{4}-\\d{2}-\\d{2})/").find(href)?.groupValues?.getOrNull(1) ?: continue
            if (href.startsWith("sentinel2/") && href.endsWith("/detections.geojson")) candidates.add(date to href)
        }
        val latest = candidates.maxByOrNull { it.first } ?: throw IllegalStateException("卫星检测目录没有可用的 Sentinel-2 数据")
        val url = BASE + "darkships/" + latest.second
        val features = JSONObject(read(url)).optJSONArray("features") ?: JSONArray()
        if (features.length() == 0) throw IllegalStateException("最新卫星检测日期没有返回有效点位")
        return listOf(DataItem(
            "reporter-darkships:" + latest.first, "Sentinel-2 卫星检测未匹配 AIS 船舶 · " + latest.first,
            "十、地理空间与卫星遥感", "The Reporter / Sentinel-2", url, parseDate(latest.first),
            "索引最新可用日期：" + latest.first + " · " + ageLabel(latest.first) +
                " · 卫星检测点数：" + features.length() + " · 样本：" + sampleProperties(features, 4),
            "卫星检测与 AIS 未匹配的船舶候选；受成像类型、云量、过境时间限制，不等于军用或可疑船舶"
        ))
    }

    private fun sampleProperties(features: JSONArray, limit: Int): String {
        val out = mutableListOf<String>()
        for (i in 0 until minOf(features.length(), limit)) {
            val props = features.optJSONObject(i)?.optJSONObject("properties") ?: continue
            val parts = mutableListOf<String>()
            listOf(
                "category", "country_code", "country_name", "service", "aircraft_type",
                "class_name", "type_designation", "hull_code", "nato_name", "record_id",
                "report", "published", "report_type", "title", "activity_date", "activity_end",
                "hull_number", "asset_label", "count", "accuracy_km", "source_pdf",
                "ship_name", "mmsi", "imo_number", "detection_id", "detection_timestamp",
                "latitude", "longitude", "cable_name", "cable_id", "distance_m", "distance_km",
                "duration_hours", "avg_speed_kn", "matched_vessel_id", "source", "gfw_source",
                "local_matched_mmsi", "local_match_distance_m", "structure_ids"
            ).forEach { key ->
                if (!props.isNull(key)) parts.add(key + "=" + props.opt(key).toString())
            }
            val upstream = props.optJSONObject("upstream")
            if (upstream != null) {
                listOf(
                    "scene_id", "speed_kn_inferred", "heading_deg_inferred", "length_m_inferred",
                    "presence_score", "matching_score", "matching_score_secondary",
                    "matching_confidence", "cloud_score", "likely_infrastructure", "potential_ice", "date"
                ).forEach { key ->
                    if (!upstream.isNull(key)) parts.add("upstream." + key + "=" + upstream.opt(key).toString())
                }
            }
            if (parts.isNotEmpty()) out.add(parts.joinToString(", "))
        }
        return out.joinToString(" | ").ifBlank { "字段结构未在样本中识别；保留原始 GeoJSON 链接" }
    }

    private fun ageLabel(date: String): String {
        val timestamp = parseDate(date)
        if (timestamp <= 0L) return "观测日期未知"
        val days = ((System.currentTimeMillis() - timestamp) / 86_400_000L).coerceAtLeast(0L)
        return "距今约" + days + "天"
    }

    private fun parseDate(value: String): Long = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(value)?.time ?: 0L
    } catch (_: Exception) { 0L }
}
