# ATLAS OSINT

面向合法公开信息的情报工作流程平台。当前版本是 **IC 式 OSINT 流程空壳**，不是新闻阅读器，也不执行实际采集。

## 当前交付

应用内已预置完整的 8 阶段工作流程：

1. 情报需求接收（Direction & Requirements）
2. 需求分析与拆解（Requirements Analysis）
3. 搜集计划与来源配置（Collection Planning）
4. 公开信息采集（Collection）
5. 处理与利用（Processing & Exploitation）
6. 分析与研判（Analysis & Production）
7. 情报产品与分发（Dissemination）
8. 持续监测与反馈（Monitoring & Feedback）

每个阶段都有目的、执行步骤、输入、预期产出和验收门槛。搜集规划还预置 11 类公开信息门类。

## 空壳边界

- 已移除旧新闻来源目录、网络请求、RSS / Atom / 网页解析、采集进度、消息时间线和旧缓存。
- 当前不接入任何来源、API、账号或外部数据服务。
- 当前不执行自动评级、情报分析、后台刷新、消息保存或报告分发。
- Manifest 不申请 INTERNET 权限，避免空壳版本发生网络访问。
- 页面上的“未接入”是实际状态，不代表后台正在运行。

## 后续实现顺序

按工作流程逐步接入：先实现需求与任务结构，再做搜集计划和连接器框架，然后实现采集、处理、分析、产品和持续监测。每个阶段必须通过实际数据和可追溯证据验收，不能以页面可打开或 HTTP 200 作为成功标准。

## Build

GitHub Actions workflow：.github/workflows/android.yml。成功后生成 atlas-osint-ic-shell-debug.apk。
