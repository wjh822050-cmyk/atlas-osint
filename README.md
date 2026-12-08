# ATLAS OSINT — Android 基础工程

当前仓库已精简为最基础的原生 Android APK 工程。

## 当前保留内容

- Android 原生应用入口
- 最小启动界面
- Android Manifest 与应用基本配置
- Gradle 构建配置
- GitHub Actions Android Debug APK 构建流程

## 当前不包含

搜索、新闻/学术/政府数据来源、证据库、监测、分析、后端服务、数据库、云同步及其他业务功能均已从当前工程移除。

## 构建 APK

需要 JDK 17、Android SDK 35 和 Gradle 8.9：

```bash
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：

`app/build/outputs/apk/debug/app-debug.apk`

当前版本只用于确认 Android 工程可构建、可安装和可启动。后续产品方向暂不在本阶段决定。
