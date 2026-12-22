# ATLAS OSINT

ATLAS OSINT 当前为 Android 空壳工程。

## 当前保留

- 原生 Android 应用入口
- Kotlin / Java 17 构建配置
- 最低 Android API 26
- GitHub Actions Debug APK 构建
- 基础首页与模块占位

## 当前未启用

- 研究任务创建、编辑与持久化
- 研究问题自动拆解
- 公开信息采集计划生成
- 新闻、RSS、搜索引擎及其他来源接入
- 网络请求、资料发现与下载
- 资料分类、评级、分析和管理

首页仅展示未来模块名称及“尚未启用”状态，不执行任何业务操作。工程不申请网络权限，不包含业务数据库或采集服务。

## Build

GitHub Actions builds and verifies the debug APK on pushes to `main`, pull requests, and manual dispatch.
