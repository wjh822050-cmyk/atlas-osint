# ATLAS OSINT

当前 Android 应用只保留三个界面功能：

- 手动刷新
- 自动刷新（应用前台运行时，每 5 分钟触发一次）
- 时间线显示区域

除此之外，不包含来源管理、数据源目录、采集与解析、搜索、研究任务、分析评级、报告、账户、设置或其他业务模块。

当前时间线为空。由于数据接入已清空，刷新操作目前只更新刷新状态，不会生成或获取新闻内容。后续若要让时间线出现真实内容，必须另行明确允许保留的数据接入能力；本版本不会自动恢复旧来源或旧业务模块。

## 构建

需要 JDK 17、Android SDK 35 和 Gradle 8.14.8：

```bash
gradle --no-daemon :app:testDebugUnitTest
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：`app/build/outputs/apk/debug/app-debug.apk`。

## 版本

应用 ID：`com.atlasosint.app`

版本：`0.5.0`（versionCode 5）。
