# 第一步：确定情报需求——联网自动填充研究框架

## 目标

用户只需输入一个研究问题。系统联网检索公开资料，自动填充一份具体、可编辑的研究框架；用户检查和修改后，点击保存为正式研究任务。

## 用户流程

1. 点击“新建研究任务”。
2. 输入一个自然语言研究问题。
3. 点击“联网自动填充研究框架”。
4. 系统通过 Firebase AI Logic 调用 Gemini Developer API，启用 Google Search grounding，根据问题自动拆分检索角度并搜索公开网页。
5. 系统自动填充任务名称、研究对象、主题、时间范围、地理范围、背景梳理、可能参与者、核心问题、研究重点和待核实事项。
6. 界面展示本次来源链接和 Google Search 建议，用户可以打开来源核对。
7. 用户修改所有需要调整的字段，点击“确认并保存研究任务”。
8. 原始问题、修改后的框架和来源快照写入本地 SQLite；以后可以离线查看、编辑和删除。

## 自动填充规则

- 必须根据本次联网检索结果填写具体信息，不得只使用本地关键词规则或模型记忆。
- 研究对象不明确时，检索并列出有来源支持的候选对象，标注需要用户选择；不得擅自猜定。
- 主题要与问题及检索到的资料相对应。
- 时间范围给出明确起止日期，并标注系统建议、允许修改。
- 地理范围根据研究对象和资料填写；证据不足时明确标记待确认。
- 背景梳理要包含具体公开事实、主要进展和关键时间点。
- 参与者只列出公开资料中实际出现的国家、机构、组织或人物，并说明公开角色；不确定项标记待核实。
- 核心问题必须针对本次研究主题，不使用泛化模板凑数。
- 研究重点要指出证据缺口、不同来源的分歧和需要进一步核实的事项。
- 区分来源支持的事实、来源观点和分析推断，不得编造事实或来源。
- 没有 Google Search grounding 元数据或没有可打开的来源链接时，联网研究失败，不生成伪装成联网结果的草案。

## 技术和本地保存

- Android 使用 Firebase AI Logic Kotlin SDK。
- Gemini 模型：gemini-3.8-flash，启用 Google Search grounding。
- 按 Google 当前要求显示 grounding 来源及 searchEntryPoint 提供的 Google Search 建议。
- 使用独立后台执行器和请求超时；网络请求不阻塞主线程或本地 SQLite 读写。
- 不在 APK 中硬编码 Gemini API 密钥。
- Firebase App Check：Debug 构建使用 debug provider；Release 构建使用 Play Integrity provider。
- SQLite schema v3 保存背景梳理、可能参与者、来源列表、Search 建议 HTML，以及 groundingSupports 建立的内容片段—来源对应关系。
- v1 到 v2、v2 到 v3 均使用显式 ALTER TABLE，不删除或重建已有任务表。
- 未配置 Firebase 时，原有本地任务管理和离线查看仍可用；联网按钮明确提示配置缺失。

## Firebase 配置与费用

需要用户在 Firebase Console 注册包名 com.atlasosint.app、启用 Gemini Developer API / AI Logic、放入 google-services.json，并登记 Debug App Check token。

截至 2026-12-08，Google Search grounding 在 Gemini Developer API 免费层不可用。付费层每月包含 5,000 次 Search 请求，超出按官方费率收费；模型 token 另计费。应用不会自动启用账单，使用前应在 Google 官方价格页核对最新费用。

## 验收标准

- 输入一个研究问题后，点击一次联网自动填充按钮即可开始研究准备。
- 研究对象、主题、时间、地区、背景、参与者、核心问题和研究重点由联网检索结果自动填写。
- 来源可以打开核对，Google Search 建议按官方要求显示。
- 所有字段可编辑，用户点击保存后才写入任务库。
- 保存后退出并重开，框架和来源仍在本地。
- 原有 schema v1 数据通过迁移完整保留。
- 无 Firebase 配置、无网络或无 grounding 来源时，明确报错，不伪装成功。
