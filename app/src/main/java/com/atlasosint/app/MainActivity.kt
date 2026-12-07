package com.atlasosint.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.atlasosint.app.core.config.AtlasConfigStore
import com.atlasosint.app.core.config.AtlasRuntimeConfig
import com.atlasosint.app.core.config.saveConfigBeforeHealthCheck
import com.atlasosint.app.core.logging.AtlasLogger
import com.atlasosint.app.core.network.AtlasHttpClient
import com.atlasosint.app.core.network.AtlasHttpStatusException
import com.atlasosint.app.core.network.ConnectivityMonitor
import com.atlasosint.app.data.backup.LocalBackupService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val application = application as AtlasApplication
        setContent {
            AtlasApp(
                application.evidenceStore,
                application.configStore,
                application.connectivityMonitor
            )
        }
    }
}

private data class AtlasTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtlasApp(
    evidenceStore: LocalEvidenceStore,
    configStore: AtlasConfigStore,
    connectivityMonitor: ConnectivityMonitor
) {
    val tabs = listOf(
        AtlasTab("总览", Icons.Default.Shield),
        AtlasTab("检索", Icons.Default.Search),
        AtlasTab("证据", Icons.AutoMirrored.Filled.Article),
        AtlasTab("监测", Icons.Default.NotificationsActive),
        AtlasTab("记录", Icons.Default.History),
        AtlasTab("设置", Icons.Default.Settings)
    )
    var selected by remember { mutableIntStateOf(0) }
    MaterialTheme {
        Scaffold(
            topBar = { TopAppBar(title = { Text("ATLAS OSINT") }) },
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selected == index,
                            onClick = { selected = index },
                            icon = { androidx.compose.material3.Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                when (selected) {
                    0 -> OverviewScreen(connectivityMonitor)
                    1 -> UnifiedSearchScreen(evidenceStore)
                    2 -> EvidenceScreen(evidenceStore)
                    3 -> PlaceholderScreen("监测中心", "监测任务与提醒服务接入后启用。")
                    4 -> PlaceholderScreen("分析记录", "调查项目、笔记和报告工作流将在后续阶段实现。")
                    else -> AtlasConfigScreen(configStore, connectivityMonitor)
                }
            }
        }
    }
}


private data class NewsArticleRow(
    val title: String,
    val url: String,
    val sourceName: String,
    val publishedAt: String?,
    val collectedAt: String,
    val excerpt: String,
    val contentHash: String
)

@Composable
private fun NewsSearchScreen(store: LocalEvidenceStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val articles = remember { mutableStateListOf<NewsArticleRow>() }
    val datasets = remember { mutableStateListOf<GovernmentDataset>() }
    val savedUrls = remember { mutableStateListOf<String>() }
    val rssClient = remember { RssNewsClient() }
    val dataGovClient = remember { DataGovClient() }
    val euDataClient = remember { EuDataClient() }
    val ukDataClient = remember { UkDataClient() }
    var query by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf(RssNewsProvider.BBC) }
    var selectedGovernmentProvider by remember { mutableStateOf("data_gov") }
    var selectedMode by remember { mutableStateOf("news") }
    var isSearching by remember { mutableStateOf(false) }
    var message by remember {
        mutableStateOf("已默认选择 BBC。政府数据可分别检索美国 Data.gov、欧盟 data.europa.eu 和英国 data.gov.uk 官方目录。")
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("全球公开资料检索", style = MaterialTheme.typography.headlineSmall)
            Text(
                "当前接入新闻 RSS 与政府公开数据目录。政府数据检索只返回目录元数据，不会自动下载数据集文件。",
                style = MaterialTheme.typography.bodySmall
            )
        }
        item {
            Text("资料类型", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedMode == "news",
                    onClick = { selectedMode = "news"; articles.clear(); datasets.clear(); savedUrls.clear() },
                    label = { Text("国际新闻") },
                    enabled = !isSearching
                )
                FilterChip(
                    selected = selectedMode == "government",
                    onClick = { selectedMode = "government"; articles.clear(); datasets.clear(); savedUrls.clear() },
                    label = { Text("政府数据") },
                    enabled = !isSearching
                )
            }
        }
        if (selectedMode == "news") {
            item {
                Text("选择新闻来源", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(RssNewsProvider.BBC, RssNewsProvider.DEUTSCHE_WELLE, RssNewsProvider.AL_JAZEERA, RssNewsProvider.EURONEWS).forEach { provider ->
                        FilterChip(
                            selected = selectedProvider == provider,
                            onClick = { selectedProvider = provider },
                            label = { Text(provider.displayName) },
                            enabled = !isSearching
                        )
                    }
                }
            }
        } else {
            item {
                Text("选择政府数据来源", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("data_gov" to "美国 Data.gov", "eu_data" to "欧盟 data.europa.eu", "uk_data" to "英国 data.gov.uk").forEach { (provider, label) ->
                        FilterChip(
                            selected = selectedGovernmentProvider == provider,
                            onClick = { selectedGovernmentProvider = provider; datasets.clear(); savedUrls.clear() },
                            label = { Text(label) },
                            enabled = !isSearching
                        )
                    }
                }
                Text(
                    when (selectedGovernmentProvider) {
                        "eu_data" -> "欧盟官方公共数据目录：data.europa.eu"
                        "uk_data" -> "英国官方公共数据目录：data.gov.uk"
                        else -> "美国官方公共数据目录：Data.gov"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Text("检索目录标题、发布机构和描述；数据集实际内容需打开原始目录页面查看。", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(if (selectedMode == "government") 160 else 200) },
                label = { Text("关键词或短语") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Button(
                enabled = !isSearching && query.trim().length >= 2,
                onClick = {
                    if (isSearching) return@Button
                    isSearching = true
                    articles.clear()
                    datasets.clear()
                    savedUrls.clear()
                    message = if (selectedMode == "government") {
                        "正在检索 ${when (selectedGovernmentProvider) { "eu_data" -> "欧盟 data.europa.eu"; "uk_data" -> "英国 data.gov.uk"; else -> "美国 Data.gov" }} 官方政府数据目录…"
                    } else {
                        "正在获取 ${selectedProvider.displayName} RSS，并在本地筛选关键词…"
                    }
                    scope.launch {
                        try {
                            if (selectedMode == "government") {
                                val results = when (selectedGovernmentProvider) {
                                    "eu_data" -> euDataClient.search(query, limit = 20)
                                    "uk_data" -> ukDataClient.search(query, limit = 20)
                                    else -> dataGovClient.search(query, limit = 20)
                                }
                                datasets.clear()
                                datasets.addAll(results)
                                val providerLabel = when (selectedGovernmentProvider) {
                                    "eu_data" -> "欧盟 data.europa.eu"
                                    "uk_data" -> "英国 data.gov.uk"
                                    else -> "美国 Data.gov"
                                }
                                message = if (results.isEmpty()) {
                                    "$providerLabel 已响应，但没有找到匹配的数据集目录。请尝试更简短或不同的关键词。"
                                } else {
                                    "检索完成：找到 ${results.size} 条 $providerLabel 政府数据目录记录。选择需要保存的资料。"
                                }
                                AtlasLogger.info(when (selectedGovernmentProvider) {
                                    "eu_data" -> "eu_data_catalogue_search_succeeded"
                                    "uk_data" -> "uk_data_catalogue_search_succeeded"
                                    else -> "data_gov_catalogue_search_succeeded"
                                })
                            } else {
                                val results = rssClient.search(query, provider = selectedProvider, maxRecords = 30).map {
                                    NewsArticleRow(
                                        it.title, it.url, when {
                                            it.url.contains("rss.dw.com") -> "Deutsche Welle · RSS"
                                            it.url.contains("aljazeera.com") -> "Al Jazeera · RSS"
                                            it.url.contains("euronews.com") -> "Euronews · RSS"
                                            else -> "BBC News · RSS"
                                        }, it.publishedAt, it.collectedAt, it.excerpt, it.contentHash
                                    )
                                }
                                articles.clear()
                                articles.addAll(results)
                                message = if (results.isEmpty()) {
                                    "RSS 已获取，但当前订阅条目中没有匹配关键词。RSS 不是全文搜索服务，请换用标题/摘要中的关键词。"
                                } else {
                                    "检索完成：找到 ${results.size} 条新闻。选择需要保存的资料。"
                                }
                                AtlasLogger.info("single_provider_rss_news_search_succeeded")
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            AtlasLogger.warn(if (selectedMode == "government") {
                                when (selectedGovernmentProvider) {
                                    "eu_data" -> "eu_data_catalogue_search_failed"
                                    "uk_data" -> "uk_data_catalogue_search_failed"
                                    else -> "data_gov_catalogue_search_failed"
                                }
                            } else "single_provider_rss_news_search_failed")
                            message = error.message ?: "公开资料来源暂时不可用，请稍后重试。"
                        } finally {
                            isSearching = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isSearching) "正在检索…" else if (selectedMode == "government") "检索政府数据" else "检索新闻") }
        }
        item { Text(message, style = MaterialTheme.typography.bodySmall) }
        items(articles, key = { it.url }) { article ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(article.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        article.url,
                        modifier = Modifier.clickable { openSourceUrl(context, article.url) },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "来源：${article.sourceName}" +
                            (article.publishedAt?.let { " · 发布时间：$it" } ?: " · 发布时间未知"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (article.excerpt.isNotBlank()) Text(article.excerpt, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openSourceUrl(context, article.url) }) { Text("打开原文") }
                        OutlinedButton(
                            enabled = article.url !in savedUrls,
                            onClick = {
                                scope.launch {
                                    try {
                                        val (_, inserted) = withContext(Dispatchers.IO) {
                                            store.saveIfAbsent(
                                                title = article.title, url = article.url,
                                                sourceName = article.sourceName, sourceType = "news",
                                                publishedAt = article.publishedAt, collectedAt = article.collectedAt,
                                                excerpt = article.excerpt, contentHash = article.contentHash
                                            )
                                        }
                                        savedUrls.add(article.url)
                                        message = if (inserted) "已保存到本地证据库；断网后仍可查看。" else "这条新闻已经存在于本地证据库。"
                                        AtlasLogger.info("news_article_saved_locally")
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        AtlasLogger.error("news_article_save_failed", error)
                                        message = "保存失败，请稍后重试。"
                                    }
                                }
                            }
                        ) { Text(if (article.url in savedUrls) "已处理" else "保存到本地证据库") }
                    }
                }
            }
        }
        items(datasets, key = { it.url }) { dataset ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(dataset.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        dataset.url,
                        modifier = Modifier.clickable { openSourceUrl(context, dataset.url) },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "来源：${dataset.sourceName}" +
                            (dataset.publisher?.let { " · 发布机构：$it" } ?: "") +
                            (dataset.modifiedAt?.let { " · 目录更新时间：$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!dataset.excerpt.isNullOrBlank()) Text(dataset.excerpt, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openSourceUrl(context, dataset.url) }) { Text("打开数据目录") }
                        OutlinedButton(
                            enabled = dataset.url !in savedUrls,
                            onClick = {
                                scope.launch {
                                    try {
                                        val (_, inserted) = withContext(Dispatchers.IO) {
                                            store.saveIfAbsent(
                                                title = dataset.title, url = dataset.url,
                                                sourceName = "${dataset.sourceName} · 政府数据目录", sourceType = "government",
                                                publishedAt = null, collectedAt = dataset.collectedAt,
                                                excerpt = dataset.excerpt, contentHash = dataset.contentHash
                                            )
                                        }
                                        savedUrls.add(dataset.url)
                                        message = if (inserted) "政府数据目录记录已保存到本地证据库。" else "这条政府数据目录记录已经存在于本地证据库。"
                                        AtlasLogger.info("government_dataset_saved_locally")
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        AtlasLogger.error("government_dataset_save_failed", error)
                                        message = "保存失败，请稍后重试。"
                                    }
                                }
                            }
                        ) { Text(if (dataset.url in savedUrls) "已处理" else "保存到本地证据库") }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewScreen(connectivityMonitor: ConnectivityMonitor) {
    val online by connectivityMonitor.online.collectAsState()
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("全球公开资料整合平台", style = MaterialTheme.typography.headlineSmall)
            Text("个人工作区 · 原生 Android 客户端")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("系统状态", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("本地证据数据库：已启用")
                    Text("网络状态：" + if (online) "已连接互联网" else "离线或网络不可用")
                    Text("远端数据同步：尚未接入")
                    Text("公开资料检索：BBC、Deutsche Welle、Al Jazeera 与 Euronews RSS 已接入")
                }
            }
        }
        item { FeatureCard("公开资料检索", "已接入 BBC、Deutsche Welle、Al Jazeera 与 Euronews RSS；其他可靠来源逐项接入") }
        item { FeatureCard("证据与来源核验", "保存原始链接、来源信息、时间戳和内容指纹") }
        item { FeatureCard("实体与事件分析", "建立证据、实体及提及关系的本地数据基础") }
        item { FeatureCard("监测与分析报告", "后续支持变化提醒和可追溯报告") }
        item { Text("说明：BBC RSS 检索直连公开来源；仅返回订阅条目的标题、摘要和原文链接。后端远端同步尚未启用。", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun EvidenceScreen(store: LocalEvidenceStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupService = remember(store) { LocalBackupService(store) }
    val evidence = remember { mutableStateListOf<LocalEvidence>() }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSourceType by remember { mutableStateOf<String?>(null) }
    var editingEvidence by remember { mutableStateOf<LocalEvidence?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isBackupBusy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    val sourceFilters = listOf(
        null to "全部",
        "web" to "网页",
        "news" to "新闻",
        "government" to "政府",
        "company" to "企业",
        "academic" to "学术",
        "international_organization" to "国际组织",
        "legal" to "法律",
        "other" to "其他"
    )

    suspend fun reload() {
        val latest = withContext(Dispatchers.IO) {
            store.searchEvidence(searchQuery, selectedSourceType)
        }
        evidence.clear()
        evidence.addAll(latest)
    }

    suspend fun refreshEvidence() {
        isLoading = true
        try {
            reload()
            message = ""
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AtlasLogger.error("local_evidence_reload_failed", error)
            message = "读取本地数据库失败。请点击“重新加载”重试；已保存的数据不会因此删除。"
        } finally {
            isLoading = false
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isBackupBusy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("Could not open backup destination")
                        output.use { backupService.exportTo(it) }
                    }
                    message = "备份文件已导出。当前备份未加密，请妥善保管。"
                    AtlasLogger.info("local_backup_exported")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    AtlasLogger.error("local_backup_export_failed", error)
                    message = "备份导出失败，请检查存储位置后重试。"
                } finally {
                    isBackupBusy = false
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingRestoreUri = uri
    }

    LaunchedEffect(store) { refreshEvidence() }

    if (pendingRestoreUri != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("确认恢复备份？") },
            text = {
                Text("恢复会替换本机当前的证据、实体和关联记录。请先导出当前备份。文件校验通过后才会在单个数据库事务中替换数据。")
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingRestoreUri
                    pendingRestoreUri = null
                    if (uri != null) {
                        isBackupBusy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val input = context.contentResolver.openInputStream(uri)
                                        ?: throw IllegalStateException("Could not open backup file")
                                    input.use { backupService.restoreFrom(it) }
                                }
                                reload()
                                message = "备份已恢复，记录和关联关系已重新加载。"
                                AtlasLogger.info("local_backup_restored")
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                AtlasLogger.error("local_backup_restore_failed", error)
                                message = "恢复失败，原有本地数据未被部分覆盖。请检查备份文件。"
                            } finally {
                                isBackupBusy = false
                            }
                        }
                    }
                }) { Text("确认恢复") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("取消") }
            }
        )
    }

    if (editingEvidence != null) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) editingEvidence = null },
            title = { Text("编辑本地资料") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it.take(500) },
                        label = { Text("资料标题") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editUrl,
                        onValueChange = { editUrl = it.take(LocalEvidenceStore.MAX_URL_LENGTH) },
                        label = { Text("公开来源 URL") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Text(
                        "来源类型、发布时间、采集时间和已有摘要会原样保留。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isSaving,
                    onClick = {
                        val original = editingEvidence ?: return@TextButton
                        val validationError = EvidenceFormValidator.validate(editTitle, editUrl)
                        if (validationError != null) {
                            message = validationError
                        } else {
                            isSaving = true
                            scope.launch {
                                try {
                                    val updated = withContext(Dispatchers.IO) {
                                        store.updateEvidence(
                                            id = original.id,
                                            title = editTitle,
                                            url = editUrl,
                                            sourceName = original.sourceName,
                                            sourceType = original.sourceType,
                                            publishedAt = original.publishedAt,
                                            collectedAt = original.collectedAt,
                                            excerpt = original.excerpt,
                                            contentHash = original.contentHash
                                        )
                                    }
                                    editingEvidence = null
                                    reload()
                                    message = if (updated) "资料已更新。" else "该记录已不存在，请刷新列表。"
                                    AtlasLogger.info("local_evidence_updated")
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    AtlasLogger.error("local_evidence_update_failed", error)
                                    message = "更新失败；原有资料未被删除。请检查输入后重试。"
                                } finally {
                                    isSaving = false
                                }
                            }
                        }
                    }
                ) { Text("保存修改") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSaving,
                    onClick = { editingEvidence = null }
                ) { Text("取消") }
            }
        )
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("本地证据库", style = MaterialTheme.typography.headlineSmall)
            Text("保存到本机 SQLite；断网可查看，重启应用后仍保留。")
        }
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(200) },
                label = { Text("搜索标题、链接、来源或摘要") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !isLoading && !isSaving && !isBackupBusy,
                    onClick = { scope.launch { refreshEvidence() } }
                ) { Text("搜索") }
                OutlinedButton(
                    enabled = !isLoading && !isSaving && !isBackupBusy,
                    onClick = {
                        searchQuery = ""
                        selectedSourceType = null
                        scope.launch { refreshEvidence() }
                    }
                ) { Text("清除筛选") }
            }
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sourceFilters.forEach { (type, label) ->
                    FilterChip(
                        selected = selectedSourceType == type,
                        onClick = {
                            if (!isLoading && !isSaving && !isBackupBusy) {
                                selectedSourceType = type
                                scope.launch { refreshEvidence() }
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(500) },
                label = { Text("资料标题") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                supportingText = { Text(title.length.toString() + "/500") }
            )
        }
        item {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it.take(LocalEvidenceStore.MAX_URL_LENGTH) },
                label = { Text("公开来源 URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                supportingText = { Text(url.length.toString() + "/" + LocalEvidenceStore.MAX_URL_LENGTH) }
            )
        }
        item {
            Button(
                enabled = !isSaving && !isLoading && !isBackupBusy,
                onClick = {
                    if (isSaving || isLoading || isBackupBusy) return@Button
                    val validationError = EvidenceFormValidator.validate(title, url)
                    if (validationError != null) {
                        message = validationError
                    } else {
                        val submittedTitle = title
                        val submittedUrl = url
                        isSaving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.save(submittedTitle, submittedUrl) }
                                title = ""
                                url = ""
                                message = "已保存到本机"
                                try {
                                    reload()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    AtlasLogger.error("evidence_saved_but_reload_failed", error)
                                    message = "资料已保存，但列表刷新失败；重新进入本页可再次加载"
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: IllegalArgumentException) {
                                message = "资料标题或来源链接不符合保存要求"
                            } catch (error: Exception) {
                                AtlasLogger.error("local_evidence_save_failed", error)
                                message = "保存本地数据失败，请检查设备存储空间后重试"
                            } finally {
                                isSaving = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isSaving) "正在保存…" else "离线保存证据") }
        }
        item {
            OutlinedButton(
                onClick = {
                    if (!isLoading && !isSaving && !isBackupBusy) {
                        scope.launch { refreshEvidence() }
                    }
                },
                enabled = !isLoading && !isSaving && !isBackupBusy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isLoading) "正在加载…" else "重新加载列表") }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { createBackupLauncher.launch("atlas-osint-backup.json") },
                    enabled = !isBackupBusy && !isSaving && !isLoading
                ) { Text("导出备份") }
                OutlinedButton(
                    onClick = { openBackupLauncher.launch(arrayOf("application/json", "text/json")) },
                    enabled = !isBackupBusy && !isSaving && !isLoading && editingEvidence == null
                ) { Text("恢复备份") }
            }
            Text(
                "备份包含证据、实体和关联；当前 JSON 备份未加密，请放在可信位置。",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (message.isNotBlank()) item { Text(message, style = MaterialTheme.typography.bodySmall) }
        item { Text("已保存 " + evidence.size + " 条（最多显示最近 100 条）", style = MaterialTheme.typography.titleMedium) }
        if (evidence.isEmpty()) item { Text("暂无本地记录。可以先保存一条公开资料来源。") }
        items(evidence, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.url,
                        modifier = Modifier.clickable { openSourceUrl(context, item.url) },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { openSourceUrl(context, item.url) }) {
                        Text("打开原文")
                    }
                    Text(
                        "保存时间：" + java.text.DateFormat.getDateTimeInstance()
                            .format(java.util.Date(item.createdAt)),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            enabled = !isSaving && !isLoading && !isBackupBusy,
                            onClick = {
                                editTitle = item.title
                                editUrl = item.url
                                editingEvidence = item
                            }
                        ) { Text("编辑") }
                        TextButton(
                            enabled = !isSaving && !isLoading && !isBackupBusy,
                            onClick = {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { store.deleteEvidence(item.id) }
                                        reload()
                                        message = "已删除该条本地记录。"
                                        AtlasLogger.info("local_evidence_deleted")
                                    } catch (error: Exception) {
                                        AtlasLogger.error("local_evidence_delete_failed", error)
                                        message = "删除失败，请重试。"
                                    }
                                }
                            }
                        ) { Text("删除") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AtlasConfigScreen(
    configStore: AtlasConfigStore,
    connectivityMonitor: ConnectivityMonitor
) {
    val online by connectivityMonitor.online.collectAsState()
    val initial = remember(configStore) { configStore.load() }
    val scope = rememberCoroutineScope()
    val httpClient = remember(configStore) { AtlasHttpClient(configStore) }
    var apiBaseUrl by remember { mutableStateOf(initial.apiBaseUrl.orEmpty()) }
    var connectTimeout by remember { mutableStateOf(initial.connectTimeoutMillis.toString()) }
    var readTimeout by remember { mutableStateOf(initial.readTimeoutMillis.toString()) }
    var retries by remember { mutableStateOf(initial.maxNetworkRetries.toString()) }
    var message by remember { mutableStateOf("") }
    var isSavingConfig by remember { mutableStateOf(false) }
    var isCheckingBackend by remember { mutableStateOf(false) }

    fun buildRuntimeConfig(): AtlasRuntimeConfig = AtlasRuntimeConfig(
        apiBaseUrl = apiBaseUrl.takeIf { it.isNotBlank() },
        connectTimeoutMillis = connectTimeout.toInt(),
        readTimeoutMillis = readTimeout.toInt(),
        maxNetworkRetries = retries.toInt()
    )

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("运行配置", style = MaterialTheme.typography.headlineSmall) }
        item { Text("网络状态：" + if (online) "已连接互联网" else "离线或网络不可用") }
        item {
            Text(
                "可测试后端健康状态。该检查只读取公开健康接口，不上传证据或个人资料；API 密钥不会写入本地配置。",
                style = MaterialTheme.typography.bodySmall
            )
        }
        item {
            OutlinedTextField(
                value = apiBaseUrl,
                onValueChange = { apiBaseUrl = it },
                label = { Text("API 基础地址（可留空）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = connectTimeout,
                onValueChange = { connectTimeout = it.filter(Char::isDigit).take(5) },
                label = { Text("连接超时（毫秒，1000–60000）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = readTimeout,
                onValueChange = { readTimeout = it.filter(Char::isDigit).take(5) },
                label = { Text("读取超时（毫秒，1000–60000）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = retries,
                onValueChange = { retries = it.filter(Char::isDigit).take(1) },
                label = { Text("网络重试次数（0–5）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Button(
                enabled = !isSavingConfig && !isCheckingBackend,
                onClick = {
                    if (isSavingConfig || isCheckingBackend) return@Button
                    val config = try {
                        buildRuntimeConfig()
                    } catch (error: Exception) {
                        message = error.message ?: "配置无效，请检查输入。"
                        return@Button
                    }
                    isSavingConfig = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { configStore.save(config) }
                            message = "配置已保存。"
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            message = error.message ?: "配置保存失败，请重试。"
                        } finally {
                            isSavingConfig = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isSavingConfig) "正在保存…" else "保存配置") }
        }
        item {
            Button(
                enabled = online && apiBaseUrl.isNotBlank() && !isCheckingBackend && !isSavingConfig,
                onClick = {
                    if (isCheckingBackend || isSavingConfig) return@Button
                    val config = try {
                        buildRuntimeConfig().copy(apiBaseUrl = apiBaseUrl)
                    } catch (error: Exception) {
                        message = error.message ?: "配置无效，请检查输入。"
                        return@Button
                    }
                    isCheckingBackend = true
                    scope.launch {
                        try {
                            val response = saveConfigBeforeHealthCheck(configStore, config) {
                                httpClient.get("/health/ready")
                            }
                            message = "后端健康检查成功：" + response.body.take(200)
                            AtlasLogger.info("backend_health_check_succeeded")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            AtlasLogger.warn("backend_health_check_failed")
                            message = when (error) {
                                is AtlasHttpStatusException -> "后端返回 HTTP " + error.statusCode
                                else -> error.message ?: "后端暂时不可用；请检查地址、网络和服务器状态。"
                            }
                        } finally {
                            isCheckingBackend = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isCheckingBackend) "正在检查…" else "保存并测试后端连接") }
        }
        if (message.isNotBlank()) item { Text(message, style = MaterialTheme.typography.bodySmall) }
    }
}

internal fun openSourceUrl(context: android.content.Context, value: String) {
    val uri = runCatching { Uri.parse(value) }.getOrNull()
    if (uri == null || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
        Toast.makeText(context, "来源链接无效，无法打开。", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "设备上没有可打开网页的浏览器。", Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        Toast.makeText(context, "打开来源失败，请稍后重试。", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun FeatureCard(title: String, detail: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, detail: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(detail)
        Spacer(Modifier.height(12.dp))
        Text("状态：开发中", style = MaterialTheme.typography.labelLarge)
    }
}
