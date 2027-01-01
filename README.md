# ATLAS OSINT

ATLAS OSINT 是面向公开信息搜集与分析的 Android 应用。

## 当前恢复版本

本分支恢复空壳重置之前的原版应用代码，包括原有的 160 个来源入口，以及原有的手动刷新、并行采集、RSS / Atom / XML / JSON 解析和新闻时间线展示功能。

来源能否成功访问取决于各发布方当前的网络可用性、Feed/API 状态和访问限制；恢复配置不等于承诺每个来源始终可用。

## 使用方式

1. 安装并打开应用。
2. 点击手动刷新开始采集。
3. 查看刷新进度与来源状态。
4. 查看按发布时间整理的新闻时间线，并可打开原始报道。

本版本不加入大模型评级或 AI 分类。

## Android

- Application ID: `com.atlasosint.app`
- Minimum Android: API 26（Android 8.0）
- Target SDK: 35
- Version: 0.51.0（versionCode 54）

## Build

GitHub Actions 会运行单元测试并构建 Debug APK，成功后上传 `atlas-osint-restored-debug` artifact。
