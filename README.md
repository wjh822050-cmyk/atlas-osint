# ATLAS OSINT

Android 公开信息采集与新闻时间线应用。

## 来源与采集

- 恢复原有 160 个新闻来源，并新增半岛电视台 Al Jazeera English，当前共 **161 个来源**。
- 支持 RSS / Atom 及原有官网数据接口；保留来源名称、发布时间和原文链接。
- 用户手动触发刷新；新内容按发布时间排序并显示在时间线。
- 来源可用性受各网站接口、网络访问和 feed 更新频率影响。

## Android

- minSdk 26（Android 8.0）。
- GitHub Actions：`.github/workflows/android.yml`。
- 不将来源目录条目等同于每次刷新均成功采集；以实际返回内容和来源状态为准。
