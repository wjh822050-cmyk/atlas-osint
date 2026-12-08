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
    results.asSequence()
        .filter(::isValidUnifiedSearchResult)
        .map { it.copy(title = it.title.trim(), url = it.url.trim(), sourceName = it.sourceName.trim()) }
        .distinctBy { it.url.lowercase() }
        .sortedWith(
            compareByDescending<UnifiedSearchResult> { it.publishedAt ?: it.sourceUpdatedAt ?: "" }
                .thenBy { it.title.lowercase() }
        )
        .toList()

/** Runs every configured source independently; one unavailable source never cancels the others. */
private class UnifiedSearchCoordinator(
    private val rssClient: RssNewsClient,
    private val crossrefClient: CrossrefSearchClient,
    private val governmentClient: GovernmentDataSearchClient,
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
                runSource("Crossref 学术资料") {
                    crossrefClient.search(query, 30).map { it.toUnifiedSearchResult() }
                }
            },
            async {
                runSource(GovernmentDataProvider.US.sourceName) {
                    governmentClient.search(query, GovernmentDataProvider.US, 30)
                }
            },
            async {
                runSource(GovernmentDataProvider.EU.sourceName) {
                    governmentClient.search(query, GovernmentDataProvider.EU, 30)
                }
            },
            async {
                runSource(GovernmentDataProvider.UK.sourceName) {
                    governmentClient.search(query, GovernmentDataProvider.UK, 30)
                }
            }
        )
        val outcomes = jobs.awaitAll().map { outcome ->
            if (outcome.error != null) outcome
            else outcome.copy(results = outcome.results.filter {
                searchRelevanceScore(query, it.title, it.excerpt) != null
            })
        }
        val merged = rankUnifiedSearchResults(mergeUnifiedSearchResults(outcomes.flatMap { it.results }), query)
        val sourceReports = outcomes.map { outcome ->
            if (outcome.error != null) {
                "${outcome.sourceLabel}：获取失败（${outcome.error}）"
            } else if (outcome.results.isEmpty()) {
                "${outcome.sourceLabel}：已响应，无有效匹配"
            } else {
                "${outcome.sourceLabel}：匹配 ${outcome.results.size} 条"
            }
        }
        merged to sourceReports
    }

    private suspend fun runSource(
        label: String,
        action: suspend () -> List<UnifiedSearchResult>
    ): UnifiedSourceOutcome = try {
        UnifiedSourceOutcome(label, action().filter(::isValidUnifiedSearchResult))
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
        UnifiedSearchCoordinator(RssNewsClient(), CrossrefSearchClient(), GovernmentDataSearchClient())
    }
    var query by remember { mutableStateOf("") }
    var selectedSource by remember { mutableStateOf("全部来源") }
    var selectedRegion by remember { mutableStateOf("全部地区") }
    var selectedCategory by remember { mutableStateOf("全部类别") }
    var selectedTimeRange by remember { mutableStateOf(UnifiedSearchTimeRange.ALL) }
    var isSearching by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("输入关键词，统一检索四个国际新闻来源、Crossref 学术资料和美国、欧盟、英国政府开放数据目录。空记录和无效链接会被过滤；单个来源不可用时，其他来源仍会继续返回结果。") }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("全球公开资料统一检索", style = MaterialTheme.typography.headlineSmall)
            Text("汇总国际新闻、学术元数据和政府开放数据集目录元数据；只显示有效且符合关键词的记录，并保留来源与原始数据集链接。", style = MaterialTheme.typography.bodySmall)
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
                    message = "正在并行检索 4 个新闻来源、Crossref 和 3 个政府数据目录…"
                    scope.launch {
                        try {
                            val (merged, sourceReports) = coordinator.search(query.trim())
                            results.addAll(merged)
                            message = buildString {
                                append("检索完成：汇总 ")
                                append(merged.size)
                                append(" 条去重结果。各来源获取情况：")
                                append("\n")
                                append(sourceReports.joinToString("\n"))
                                append("\n注意：来源显示“已响应、匹配 0 条”代表请求成功，但当前公开订阅内容中没有匹配项；不代表该媒体全球全部报道均已检索。")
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
                        listOf("全部类别", "国际新闻", "学术研究", "政府开放数据")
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
                "学术研究" -> UnifiedSearchSourceType.ACADEMIC
                "政府开放数据" -> UnifiedSearchSourceType.GOVERNMENT_DATA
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
                        "来源：${result.sourceName} · " +
                            (when (result.sourceType) {
                                UnifiedSearchSourceType.NEWS -> "国际新闻"
                                UnifiedSearchSourceType.ACADEMIC -> "学术研究"
                                UnifiedSearchSourceType.GOVERNMENT_DATA -> "政府开放数据"
                            }) +
                            (result.region?.let { " · 地区：$it" } ?: "") +
                            (result.publisher?.let { " · 发布机构：$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                    result.publishedAt?.let { Text("发布时间：$it", style = MaterialTheme.typography.bodySmall) }
                    result.excerpt?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openSourceUrl(context, result.url) }) {
                            Text("打开原文")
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
                                                sourceType = result.sourceType.name.lowercase(),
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
