package com.atlasosint.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var evidenceStore: LocalEvidenceStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        evidenceStore = LocalEvidenceStore(applicationContext)
        setContent { AtlasApp(evidenceStore) }
    }

    override fun onDestroy() {
        if (::evidenceStore.isInitialized) evidenceStore.close()
        super.onDestroy()
    }
}

private data class AtlasTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtlasApp(evidenceStore: LocalEvidenceStore) {
    val tabs = listOf(
        AtlasTab("总览", Icons.Default.Shield),
        AtlasTab("检索", Icons.Default.Search),
        AtlasTab("证据", Icons.AutoMirrored.Filled.Article),
        AtlasTab("监测", Icons.Default.NotificationsActive),
        AtlasTab("记录", Icons.Default.History)
    )
    var selected by remember { mutableIntStateOf(0) }
    MaterialTheme {
        Scaffold(
            topBar = { TopAppBar(title = { Text("ATLAS OSINT") }) },
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(selected = selected == index, onClick = { selected = index },
                            icon = { androidx.compose.material3.Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) })
                    }
                }
            }
        ) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                when (selected) {
                    0 -> OverviewScreen()
                    1 -> PlaceholderScreen("全球公开资料检索", "下一阶段接入合法公开数据源，并显示来源、采集时间与链接。")
                    2 -> EvidenceScreen(evidenceStore)
                    3 -> PlaceholderScreen("监测中心", "主题监测和预警服务接入后启用。")
                    else -> PlaceholderScreen("分析记录", "集中管理分析草稿、报告版本与审计记录。")
                }
            }
        }
    }
}

@Composable
private fun OverviewScreen() {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("全球公开资料整合平台", style = MaterialTheme.typography.headlineSmall)
            Text("个人工作区 · 原生 Android 客户端")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("系统状态", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("客户端工程已建立")
                    Text("本地证据保存：已启用")
                    Text("云端数据服务：尚未接入")
                    Text("真实检索：尚未启用")
                }
            }
        }
        item { FeatureCard("公开资料检索", "统一搜索新闻、学术、企业与政府开放数据") }
        item { FeatureCard("证据与来源核验", "保留原始链接、时间戳、来源说明和内容指纹") }
        item { FeatureCard("实体与事件分析", "逐步构建实体消歧、关系网络和事件时间线") }
        item { FeatureCard("监测与分析报告", "支持主题监测、变化提醒和可追溯报告") }
        item { Text("说明：尚未接入的数据源不会显示为真实检索结果。", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun EvidenceScreen(store: LocalEvidenceStore) {
    val scope = rememberCoroutineScope()
    val evidence = remember { mutableStateListOf<LocalEvidence>() }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    suspend fun reload() {
        val latest = withContext(Dispatchers.IO) { store.getLatest() }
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
        } catch (_: Exception) {
            message = "读取本地数据库失败。请点击“重新加载”重试；已保存的数据不会因此删除。"
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(store) { refreshEvidence() }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("本地证据库", style = MaterialTheme.typography.headlineSmall)
            Text("保存到本机 SQLite；断网可查看，重启应用后仍保留。")
        }
        item {
            OutlinedTextField(value = title, onValueChange = { title = it.take(500) },
                label = { Text("资料标题") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                supportingText = { Text("${title.length}/500") })
        }
        item {
            OutlinedTextField(value = url, onValueChange = { url = it.take(LocalEvidenceStore.MAX_URL_LENGTH) },
                label = { Text("公开来源 URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                supportingText = { Text("${url.length}/${LocalEvidenceStore.MAX_URL_LENGTH}") })
        }
        item {
            Button(
                enabled = !isSaving && !isLoading,
                onClick = {
                    if (isSaving || isLoading) return@Button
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
                                } catch (_: Exception) {
                                    message = "资料已保存，但列表刷新失败；重新进入本页可再次加载"
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: IllegalArgumentException) {
                                message = "资料标题或来源链接不符合保存要求"
                            } catch (_: Exception) {
                                message = "保存本地数据失败，请检查设备存储空间后重试"
                            } finally {
                                isSaving = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isSaving) "正在保存…" else "离线保存证据") }
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
        }
        item {
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    if (!isLoading && !isSaving) {
                        isLoading = true
                        scope.launch { refreshEvidence() }
                    }
                },
                enabled = !isLoading && !isSaving,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (isLoading) "正在加载…" else "重新加载列表") }
        }
        item { Text("已保存 ${evidence.size} 条（最多显示最近 100 条）", style = MaterialTheme.typography.titleMedium) }
        if (evidence.isEmpty()) item { Text("暂无本地记录。可以先保存一条公开资料来源。") }
        items(evidence, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(item.url, style = MaterialTheme.typography.bodySmall)
                    Text("保存时间：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(item.savedAt))}",
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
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
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(detail)
        Spacer(Modifier.height(12.dp))
        Text("状态：开发中", style = MaterialTheme.typography.labelLarge)
    }
}
