package com.atlasosint.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.atlasosint.app.core.logging.AtlasLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class UnifiedSourceOutcome(
    val sourceLabel: String,
    val results: List<UnifiedSearchResult>,
    val error: String? = null
)

internal fun mergeUnifiedSearchResults(results: List<UnifiedSearchResult>): List<UnifiedSearchResult> =
    results.distinctBy { it.url.trim().lowercase() }
        .sortedWith(
            compareByDescending<UnifiedSearchResult> { it.publishedAt ?: it.sourceUpdatedAt ?: "" }
                .thenBy { it.title.lowercase() }
        )

/** Runs every configured source independently; one unavailable source never cancels the others. */
private class UnifiedSearchCoordinator(
    private val rssClient: RssNewsClient,
    private val dataGovClient: DataGovClient,
    private val euDataClient: EuDataClient,
    private val ukDataClient: UkDataClient
) {
    suspend fun search(query: String): Pair<List<UnifiedSearchResult>, List<String>> = coroutineScope {
        val jobs = listOf(
            async {
                runSource("BBC") {
                    rssClient.search(query, RssNewsProvider.BBC, 30)
                        .map { it.toUnifiedSearchResult(RssNewsProvider.BBC) }
                }
            },
            async {
                runSource("Deutsche Welle") {
                    rssClient.search(query, RssNewsProvider.DEUTSCHE_WELLE, 30)
                        .map { it.toUnifiedSearchResult(RssNewsProvider.DEUTSCHE_WELLE) }
                }
            },
            async {
                runSource("Al Jazeera") {
                    rssClient.search(query, RssNewsProvider.AL_JAZEERA, 30)
                        .map { it.toUnifiedSearchResult(RssNewsProvider.AL_JAZEERA) }
                }
            },
            async {
                runSource("Euronews") {
                    rssClient.search(query, RssNewsProvider.EURONEWS, 30)
                        .map { it.toUnifiedSearchResult(RssNewsProvider.EURONEWS) }
                }
            },
            async {
                runSource("美国 Data.gov") {
                    dataGovClient.search(query, 20).map { it.toUnifiedSearchResult() }
                }
            },
            async {
                runSource("欧盟 data.europa.eu") {
                    euDataClient.search(query, 20).map { it.toUnifiedSearchResult() }
                }
            },
            async {
                runSource("英国 data.gov.uk") {
                    ukDataClient.search(query, 20).map { it.toUnifiedSearchResult() }
                }
            }
        )
        val outcomes = jobs.awaitAll()
        val merged = mergeUnifiedSearchResults(outcomes.flatMap { it.results })
        val failures = outcomes.filter { it.error != null }
            .map { "${it.sourceLabel}：${it.error}" }
        merged to failures
    }

    private suspend fun runSource(
        label: String,
        action: suspend () -> List<UnifiedSearchResult>
    ): UnifiedSourceOutcome = try {
        UnifiedSourceOutcome(label, action())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        UnifiedSourceOutcome(label, emptyList(), error.message ?: "来源暂时不可用")
    }
}

@Composable
internal fun UnifiedSearchScreen(store: LocalEvidenceStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val results = remember { mutableStateListOf<UnifiedSearchResult>() }
    val savedUrls = remember { mutableStateListOf<String>() }
    val coordinator = remember {
        UnifiedSearchCoordinator(RssNewsClient(), DataGovClient(), EuDataClient(), UkDataClient())
    }
    var query by remember { mutableStateOf("") }
    var selectedSource by remember { mutableStateOf("全部来源") }
    var selectedRegion by remember { mutableStateOf("全部地区") }
    var selectedCategory by remember { mutableStateOf("全部类别") }
    var selectedTimeRange by remember { mutableStateOf(UnifiedSearchTimeRange.ALL) }
    var isSearching by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("输入关键词后，一次检索已接入的 4 个国际新闻来源和 3 个政府数据目录。单个来源不可用时，其他来源仍会继续返回结果。") }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("全球公开资料统一检索", style = MaterialTheme.typography.headlineSmall)
            Text("一次查询全部已接入来源；新闻与政府目录统一展示。政府数据结果是目录元数据，不代表已下载数据集内容。", style = MaterialTheme.typography.bodySmall)
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(160) },
                label = { Text("关键词或短语") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Button(
                enabled = !isSearching && query.trim().length >= 2,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (isSearching) return@Button
                    isSearching = true
                    results.clear()
                    savedUrls.clear()
                    selectedSource = "全部来源"
                    selectedRegion = "全部地区"
                    selectedCategory = "全部类别"
                    selectedTimeRange = UnifiedSearchTimeRange.ALL
                    message = "正在并行检索全部 7 个来源…"
                    scope.launch {
                        try {
                            val (merged, failures) = coordinator.search(query.trim())
                            results.addAll(merged)
                            message = buildString {
                                append("检索完成：汇总 ")
                                append(merged.size)
                                append(" 条去重结果。")
                                if (failures.isNotEmpty()) {
                                    append(" 有 ")
                                    append(failures.size)
                                    append(" 个来源暂不可用，其他来源结果已保留。")
                                    append("\n")
                                    append(failures.joinToString("\n"))
                                } else {
                                    append(" 所有来源均已响应。")
                                }
                            }
                            AtlasLogger.info("unified_public_source_search_completed")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            message = error.message ?: "统一检索暂时失败，请稍后重试。"
                            AtlasLogger.warn("unified_public_source_search_failed")
                        } finally {
                            isSearching = false
                        }
                    }
                }
            ) { Text(if (isSearching) "正在检索…" else "检索全部来源") }
        }
        item {
            val sourceOptions = listOf("全部来源") + results.map { it.sourceName }.distinct().sorted()
            val regionValues = results.mapNotNull { it.region }.distinct().sorted()
            val regionOptions = listOf("全部地区") + regionValues +
                if (results.any { it.region == null }) listOf("未标注") else emptyList()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("筛选结果", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterDropdown("来源", selectedSource, sourceOptions) { selectedSource = it }
                    FilterDropdown("地区", selectedRegion, regionOptions) { selectedRegion = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterDropdown(
                        "类别",
                        selectedCategory,
                        listOf("全部类别", "国际新闻", "政府数据目录")
                    ) { selectedCategory = it }
                    FilterDropdown(
                        "时间",
                        selectedTimeRange.label,
                        UnifiedSearchTimeRange.entries.map { it.label }
                    ) { label ->
                        selectedTimeRange = UnifiedSearchTimeRange.entries.first { it.label == label }
                    }
                }
            }
        }
        item { Text(message, style = MaterialTheme.typography.bodySmall) }
        val visibleResults = filterUnifiedSearchResults(
            results = results,
            sourceName = selectedSource.takeUnless { it == "全部来源" },
            region = selectedRegion.takeUnless { it == "全部地区" },
            sourceType = when (selectedCategory) {
                "国际新闻" -> UnifiedSearchSourceType.NEWS
                "政府数据目录" -> UnifiedSearchSourceType.GOVERNMENT
                else -> null
            },
            timeRange = selectedTimeRange
        )
        item {
            Text("显示 ${visibleResults.size} / ${results.size} 条结果", style = MaterialTheme.typography.bodySmall)
        }
        items(visibleResults, key = { it.id }) { result ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(result.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        result.url,
                        modifier = Modifier.clickable { openSourceUrl(context, result.url) },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "来源：${result.sourceName} · ${if (result.sourceType == UnifiedSearchSourceType.NEWS) "国际新闻" else "政府数据"}" +
                            (result.region?.let { " · 地区：$it" } ?: "") +
                            (result.publisher?.let { " · 发布机构：$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                    result.publishedAt?.let { Text("发布时间：$it", style = MaterialTheme.typography.bodySmall) }
                    result.sourceUpdatedAt?.let { Text("目录更新时间：$it", style = MaterialTheme.typography.bodySmall) }
                    result.excerpt?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openSourceUrl(context, result.url) }) {
                            Text(if (result.sourceType == UnifiedSearchSourceType.NEWS) "打开原文" else "打开数据目录")
                        }
                        OutlinedButton(
                            enabled = result.url !in savedUrls,
                            onClick = {
                                scope.launch {
                                    try {
                                        val (_, inserted) = withContext(Dispatchers.IO) {
                                            store.saveIfAbsent(
                                                title = result.title,
                                                url = result.url,
                                                sourceName = result.sourceName,
                                                sourceType = if (result.sourceType == UnifiedSearchSourceType.NEWS) "news" else "government",
                                                publishedAt = result.publishedAt,
                                                collectedAt = result.collectedAt,
                                                excerpt = result.excerpt.orEmpty(),
                                                contentHash = result.contentHash
                                            )
                                        }
                                        savedUrls.add(result.url)
                                        message = if (inserted) "已保存到本地证据库；断网后仍可查看。" else "这条记录已经存在于本地证据库。"
                                        AtlasLogger.info("unified_search_result_saved_locally")
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        AtlasLogger.error("unified_search_result_save_failed", error)
                                        message = "保存失败，请稍后重试。"
                                    }
                                }
                            }
                        ) { Text(if (result.url in savedUrls) "已保存" else "保存到本地证据库") }
                    }
                }
            }
        }
    }
}
