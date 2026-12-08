# ATLAS OSINT — Android 个人公开信息研究工作台

当前模块聚焦第一步：确定情报需求。用户输入一个研究问题，系统联网查找公开资料，自动填好研究框架；用户检查、修改后保存。

## 第一步：确定情报需求

- 点击“新建研究任务”，输入一个自然语言问题。
- 点击“联网自动填充研究框架”。
- 系统使用 Firebase AI Logic 调用 Gemini，并启用 Google Search grounding，按问题自动检索公开网页。
- 自动填写任务名称、研究对象、主题、时间范围、地理范围、初步背景、可能参与者、核心问题、研究重点和待核实事项。
- 显示本次检索来源与 Google Search 建议，用户可打开网页核对。
- 所有字段可修改；点击“确认并保存研究任务”后才写入本机 SQLite。
- 如果服务没有返回可核对的 Google Search 来源，系统会报错，不会把模型记忆伪装成联网检索结果。
- 原始问题、框架内容和来源快照保存在本机，之后可离线查看和编辑。

## 启用联网研究

本仓库不包含个人 Firebase 项目配置。启用联网能力需要：

1. 在 Firebase Console 创建项目，并注册 Android 应用，包名为 com.atlasosint.app。
2. 在 Firebase Console 的 AI Services > AI Logic 中启用 Gemini Developer API。
3. 下载该项目的 google-services.json，放入仓库 app 文件夹。
4. 保持 Firebase App Check 对 AI Logic 的保护。首次运行 Debug APK 后，从 Logcat 获取 App Check debug token，并在 Firebase Console 的 App Check 中登记该令牌。
5. 完成配置后重新构建 APK。

项目通过 Firebase AI Logic 的代理服务调用模型，不在 APK 中硬编码 Gemini API 密钥。google-services.json 包含 Firebase 客户端配置标识，不要把服务端密钥或 App Check debug token 写入源代码。

当前分支没有用户自己的 google-services.json。因此 APK 可以在没有 Firebase 配置时正常构建和使用本地任务管理；联网按钮会明确提示配置缺失，不会假装联网成功。

## 费用提示

Firebase AI Logic 服务本身不收费，但 Gemini Developer API 的模型调用和搜索工具按所选层级计费。按 2026-12-08 查阅的官方价格说明，Google Search grounding 在 Gemini Developer API 免费层不可用；付费层每月包含 5,000 次 Google Search 请求，超出后按每 1,000 次 14 美元计费。Gemini 3.8 Flash 的输入和输出 token 另计费，且官方列出的 2027-01-01 起价格高于 2026 年底价格。请在 Firebase / Google AI Studio 的项目账单页面核对最新价格和限制。应用不会替用户启用付费账单。

## 本地数据与稳定性

- 本地数据库使用 Android SQLite。
- 网络研究在独立后台执行器中运行，不阻塞数据库读写或主界面。
- 任务和来源保存在本机，断网时仍可查看已经保存的研究任务。
- 数据库 schema 升级到版本 3：v1→v2 增加背景、参与者、来源与 Search 建议字段；v2→v3 增加内容片段与来源的对应关系。所有升级使用显式 ALTER TABLE，不删除已有任务表。

## 当前不包含

这一步只生成研究需求和初步公开资料框架，不代替后续系统化全球资料采集、证据库、实体关系分析、交叉验证、监测预警和情报报告。

## 构建与测试

需要 JDK 17、Android SDK 35 和 Gradle 8.14.8：

~~~bash
gradle --no-daemon :app:testDebugUnitTest
gradle --no-daemon :app:assembleDebug
~~~

APK 输出位置：app/build/outputs/apk/debug/app-debug.apk
