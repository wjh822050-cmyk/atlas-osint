# ATLAS OSINT

ATLAS OSINT 是一个 Android 本地新闻归档与分类应用。

## 当前状态

- **所有外部新闻来源已清空**：当前没有登记任何 RSS、API、RSSHub 或栏目网页来源。
- **网络采集已停用**：应用前台和后台均不会自动请求新闻来源。
- **本地历史归档保留**：已有报道、分类和本地数据库不会因本次来源清理而删除。
- **本地分类功能保留**：仍可浏览本机已保存的报道，并使用确定性规则维护分类。
- 旧归档文章仍可通过 HTTPS 原文链接打开。

## 构建

需要 JDK 17、Android SDK 35 和 Gradle 8.14.8。

```bash
gradle --no-daemon :app:testDebugUnitTest
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：`app/build/outputs/apk/debug/app-debug.apk`。

## 应用信息

- 应用 ID：`com.atlasosint.app`
- 数据库：Android 内置 SQLite
