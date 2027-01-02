# ATLAS 阅读器

当前应用保留轻量新闻阅读器框架：

- 新闻时间线：显示本机已保存文章，按发布时间倒序排列。
- 手动刷新：保留手动刷新入口。
- 自动刷新：保留自动刷新设置。
- 文章可查看详情并跳转原文。

**当前新闻来源目录为空：所有 RSS/Atom 来源均已清除。** 因没有配置来源，刷新不会获取新文章；本机已有文章是否保留不受此次来源清理影响。

## Android

- minSdk 26（Android 8.0+）
- 版本：0.56.3（versionCode 62）
- GitHub Actions：`.github/workflows/android.yml`；构建产物：`atlas-reader-0.56.3`
- 只有 CI 构建和 APK Artifact 上传成功后，才提供可安装 APK。
