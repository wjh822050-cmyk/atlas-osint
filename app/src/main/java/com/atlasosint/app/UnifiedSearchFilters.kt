package com.atlasosint.app

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class UnifiedSearchTimeRange(val label: String, val maxAgeMillis: Long?) {
    ALL("不限时间", null),
    LAST_24_HOURS("最近 24 小时", 24L * 60 * 60 * 1000),
    LAST_7_DAYS("最近 7 天", 7L * 24 * 60 * 60 * 1000),
    LAST_30_DAYS("最近 30 天", 30L * 24 * 60 * 60 * 1000)
}

internal fun filterUnifiedSearchResults(
    results: List<UnifiedSearchResult>,
    sourceName: String? = null,
    region: String? = null,
    sourceType: UnifiedSearchSourceType? = null,
    timeRange: UnifiedSearchTimeRange = UnifiedSearchTimeRange.ALL,
    nowMillis: Long = System.currentTimeMillis()
): List<UnifiedSearchResult> {
    val cutoff = timeRange.maxAgeMillis?.let { nowMillis - it }
    return results.filter { result ->
        val matchesSource = sourceName == null || result.sourceName == sourceName
        val matchesRegion = when (region) {
            null -> true
            "未标注" -> result.region == null
            else -> result.region.equals(region, ignoreCase = true)
        }
        val matchesType = sourceType == null || result.sourceType == sourceType
        val timestamp = result.publishedAt ?: result.sourceUpdatedAt
        val matchesTime = cutoff == null || timestamp?.let(::parseUnifiedTimestamp)
            ?.let { it in cutoff..nowMillis } == true
        matchesSource && matchesRegion && matchesType && matchesTime
    }
}

private fun parseUnifiedTimestamp(value: String): Long? {
    return runCatching { Instant.parse(value).toEpochMilli() }
        .recoverCatching {
            ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }
        .getOrNull()
}

@Composable
internal fun FilterDropdown(
    label: String,
    selected: String,
    options: List<String>,
    onSelected: (String) -> Unit
) {
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        androidx.compose.material3.OutlinedButton(onClick = { expanded = true }) {
            androidx.compose.material3.Text("$label：$selected")
        }
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { androidx.compose.material3.Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
