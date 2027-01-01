# ATLAS OSINT

Android 基础空壳工程。当前版本只保留应用外壳和历史来源配置，不运行任何公开信息采集功能。

## 当前状态

- 主界面为空壳：只显示 ATLAS OSINT 与空内容状态。
- 完整保留此前的 160 个来源名称和 URL，位于 `AtlasSourceCatalog.kt`，作为未启用的本地配置。
- 来源配置不会被主界面加载或展示，不会发起网络请求。
- 已移除台海专题指标目录和专题采集逻辑。
- 已移除 INTERNET 权限；当前 APK 无网络访问权限。
- 不包含自动刷新、手动刷新、后台任务、服务、定时任务、新闻时间线或预置数据。
- 不依赖 Firebase、AI 服务或付费 API。

## 来源配置

160 个历史来源配置完整保存在：

`app/src/main/java/com/atlasosint/app/AtlasSourceCatalog.kt`

恢复来源配置不代表这些网站当前均可访问，也不代表已经启用采集。

## 构建

- minSdk 26（Android 8.0+）
- versionName 0.50.0
- versionCode 53
- GitHub Actions：`.github/workflows/android.yml`
