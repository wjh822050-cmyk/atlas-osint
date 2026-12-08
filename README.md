# ATLAS OSINT

当前仓库已重置为最小 Android 工程空壳，等待重新确定产品方向。

## 当前仅保留

- 一个原生 Android 应用模块（Kotlin）。
- 一个最小启动页面。
- Android Gradle Plugin、Kotlin 插件和基础 Gradle 配置。
- GitHub Actions 调试构建与单元测试工作流。

## 当前不包含

原有研究需求、问题拆解、信息搜集计划、联网采集、外部数据源、SQLite 数据层、业务模型和相关测试均已从当前工程版本移除。

## 构建

需要 JDK 17、Android SDK 35 和 Gradle 8.14.8：

```bash
gradle --no-daemon :app:testDebugUnitTest
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：`app/build/outputs/apk/debug/app-debug.apk`。

## 版本

应用 ID：`com.atlasosint.app`

本次空壳版本：`0.4.0`（versionCode 4）。
