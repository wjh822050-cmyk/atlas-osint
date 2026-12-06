package com.atlasosint.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AtlasApp() }
    }
}

private data class AtlasTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtlasApp() {
    val tabs = listOf(
        AtlasTab("总览", Icons.Default.Shield),
        AtlasTab("检索", Icons.Default.Search),
        AtlasTab("证据", Icons.Default.Article),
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
            Surface(modifier = Modifier.fillMaxSize().padding(padding)) {
                when (selected) {
                    0 -> OverviewScreen()
                    1 -> PlaceholderScreen("全球公开资料检索", "下一阶段接入可合法访问的公开数据源，并显示来源、采集时间与链接。")
                    2 -> PlaceholderScreen("证据库", "保存检索结果、原始来源、内容指纹与核验记录。")
                    3 -> PlaceholderScreen("监测中心", "创建主题监测任务；后端任务调度接入后启用。")
                    else -> PlaceholderScreen("分析记录", "集中管理分析草稿、报告版本与审计记录。")
                }
            }
        }
    }
}

@Composable
private fun OverviewScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("全球公开资料整合平台", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text("个人工作区 · 原生 Android 客户端")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("系统状态", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("客户端工程已建立")
                    Text("数据服务：尚未接入")
                    Text("真实检索：尚未启用")
                    Text("证据同步：尚未启用")
                }
            }
        }
        item { FeatureCard("公开资料检索", "统一搜索新闻、学术、企业与政府开放数据") }
        item { FeatureCard("证据与来源核验", "保留原始链接、时间戳、来源说明和内容指纹") }
        item { FeatureCard("实体与事件分析", "逐步构建实体消歧、关系网络和事件时间线") }
        item { FeatureCard("监测与分析报告", "支持主题监测、变化提醒和可追溯报告") }
        item {
            Text(
                "说明：当前版本是可继续开发的客户端基础工程，不展示虚构情报或伪造检索结果。",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun FeatureCard(title: String, detail: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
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
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(detail)
        Spacer(Modifier.height(12.dp))
        Text("状态：开发中", style = MaterialTheme.typography.labelLarge)
    }
}
