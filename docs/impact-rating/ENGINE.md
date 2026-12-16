# Kotlin 纯本地影响评级引擎（第一版）

## 目标与边界

- 根据报道描述的事件和声称造成的影响评估等级；事实是否独立核实单独记录，不因未核实自动降级。计划、威胁和预测只评其公告/表态本身的现实影响，不把未来后果提前计入。
- 纯 Kotlin、确定性执行；不调用 AI 模型、云服务或网络。
- 不读取新闻分类结果作为评级依据；政治、军事、经济等领域本身不加分。
- 不把单个敏感词或严重措辞直接映射为等级。
- 每次评级返回等级、状态、中文理由、证据片段、影响范围、不确定性和事件状态。
- 若文本没有可识别的具体事件，返回 material_insufficient，level = null；不得伪造一级。若已识别常规公告、表态、计划或其他低影响事件，则按现实影响评为一级。

## 输入契约

`ImpactArticle` 接收标题、摘要和正文。优先使用正文；正文为空时使用摘要；标题用于事件识别和补充语境。评级已接入分类新闻列表：列表从本地归档分页读取文章，在后台线程调用引擎，点击评级可查看理由与证据。

## 新闻管线与正文覆盖

- 前台刷新和 WorkManager 后台刷新共用 `NewsRssArticleParser`，避免两套 RSS 正文提取规则漂移。
- `description` / Atom `summary` 作为摘要；RSS `content:encoded` / Atom `content` 作为独立的订阅源内容字段。
- `ArticleContentCoverage` 标记材料来源：`summary_only`、`rss_syndicated`、`unknown`、`webpage_full_text`。只有网页正文经过来源、重定向、大小、内容类型和文本质量检查后才标记为 `webpage_full_text`。
- 数据库压缩保存内容并持久化覆盖状态；分类分页读取时解压正文后再评级。评级详情会区分已验证网页正文、RSS 供稿内容和摘要。
- 网页提取仅允许已登记来源的 HTTPS 原文文章 URL；每次重定向重新校验白名单，限制连接/读取超时、最多 2 次重定向和 1 MiB 响应体。正文不足、非 HTML、HTTP 错误或超时均回退保留 RSS 内容。每轮最多尝试 3 篇待补正文报道，失败后 24 小时再试。
- 原文明确返回 HTTP 404/410 时，将报道从类别列表软隐藏，但不删除数据库记录；每 7 天复核，若恢复为 HTTP 200 则重新显示。超时、403、429 和其他临时错误不会触发隐藏。
- 当前 RSS 实测发现 BBC 中文、德国之声中文和中央社抽样订阅源只提供 `description`，没有 `content:encoded` / Atom `content`；这些报道目前只能以摘要评级。详见 `RSS-CONTENT-COVERAGE.md`。

## 判定顺序

1. **事件识别**：若标题、摘要和正文均无法识别具体事件，返回 material_insufficient，level = null；这不是一级。
2. **事实核实与事件阶段分离**：未核实的报道主张仍按所述影响评级；威胁、提议、计划、预测只按公告/表态本身当前影响评级，不计入未来后果。
3. **事实组合提取**：分别识别影响范围、后果程度、关键系统、持续性/恢复情况和战略变化。单个词只作为线索，不单独决定等级。
4. **由高到低匹配**：
   - 五级：必须同时出现全球范围、灾难性/系统性后果和持续或根本性变化证据。
   - 四级：跨国持续严重冲击，或国家关键系统严重失灵；局部核武器实际使用只有在严重后果和区域战略变化同时成立时才可到四级。
   - 三级：国家级、多地区或跨国实质影响，基本制度和关键系统仍保持运行。
   - 二级：单一地区、机构系统、行业或特定群体受到明确但可控的影响。
   - 一级：文本明确支持局部、轻微或迅速受控的实际后果。
5. **拒绝虚构低分**：有明确低影响事件时可评一级；没有可识别事件时返回 material_insufficient，不自动落入一级。

## 输出状态

- `rated`：`level` 为 1–5，并附中文等级标签。
- material_insufficient：输入材料没有可识别的具体事件，level = null，标题显示“暂无可评级材料”。

事实未核实和事件尚未发生不再作为取消影响等级的理由；分别写入核实情况与事件状态。material_insufficient 不是第六级。

## 验收

`ImpactRatingEngineTest` 直接读取冻结的 JSON fixture，逐项核对全部34个样本的 `ratingStatus` 和 `expectedLevel`，并检查解释字段完整。另有反例测试，防止核威胁、未来风险预测被提前升为高等级，以及防止已发生的严重影响被同一报道中的未来预测语句压低。Robolectric 集成测试覆盖 RSS XML 解析、压缩归档保存、分类读取、正文解压、评级调用、网页正文补充队列冷却，以及数据库 v10 升级到 v13 时保留正文和分类，并覆盖链接软隐藏、保留归档和恢复显示。

样本通过只证明规则符合当前冻结样本，不等于真实新闻的准确率已经得到证明。17 条真实样本仅作为回归样本，不足以证明全领域准确率，且当前缺少真实五级样本。正式校准必须增加独立人工标注集，按五个等级分别报告混淆矩阵、precision、recall、F1 和每级样本数；不能只报告总体通过率。网页提取目前是限量、尽力而为的补充，不保证每篇报道都能获得全文。


## 官方技术与评估依据

- Android 本地单元测试：纯 Kotlin 评级规则应优先通过 JVM 单元测试验证输入/输出和边界行为。https://developer.android.com/training/testing/local-tests
- Android 设备测试：标题评级、点击详情和 Activity 实际交互属于设备/UI 行为，应通过 instrumented tests 在模拟器或真机验证。https://developer.android.com/training/testing/instrumented-tests
- Kotlin 官方编码规范：https://kotlinlang.org/docs/coding-conventions.html
- NIST SP 800-30 Rev.1：风险评估将影响后果与发生可能性分别分析；本项目借鉴“影响与不确定性分开记录”的方法，不将 NIST 风险等级直接当作新闻五级标准。https://csrc.nist.gov/pubs/sp/800/30/r1/final
- scikit-learn 官方评估文档：多类别结果应检查混淆矩阵及逐类 precision、recall、F1 和 support，而不是只看总体准确率。https://scikit-learn.org/stable/modules/model_evaluation.html

## 真实新闻校准要求

当前 17 条真实新闻仅作回归样本，不构成全领域准确率证明，且缺少真实五级样本。正式校准必须使用独立人工标注集，按事件去重并隔离调参集与验收集；五个等级均须有真实样本，并按来源、领域、事件阶段及正文覆盖状态检查。每次报告逐级混淆矩阵、precision、recall、F1、support，并单独列出跨两级以上的严重误差。不得为了让算法通过而修改人工标签。


## 多句证据聚合修正（2026-12-16）

旧实现只尝试把标题与正文句子配对，并从候选句段中选一个命中标记最多的片段。若同一事件的地理范围出现在一句、严重后果出现在下一句，且正文没有完整重复标题中的固定长短语，范围和严重程度就无法同时进入评级判断，容易回落到二级。

当前修正会在标题、摘要和正文的非否定事件句之间建立关联；仅当句段共享具体事件标识，或存在明确指向该事件的因果表述时，才把关联句段作为同一证据组分析。无关联的不同事件仍分开处理。新增正向测试覆盖“多国能源供应中断持续数周”与下一句“该中断导致工业和居民生活受到严重影响”的跨句组合，并新增反向测试防止不同地区的不同事件被错误拼接。

官方方法依据仅用于指导评价维度，不将基础设施风险评分直接等同于新闻影响等级：爱尔兰政府关键基础设施指南分别评价 Scope、Severity、Time Related，并考虑依赖/相互依赖；欧盟委员会 2025 指南强调影响程度与持续时间、跨行业/跨境依赖和级联效应；NIST SP 800-30 Rev.1 强调描述影响后果、证据来源、假设和不确定性。ATLAS 的五级新闻尺度仍是产品自定义标准。

- https://assets.gov.ie/static/documents/strategic-emergency-management-guideline-3-critical-infrastructure-resilience-version-.pdf
- https://eur-lex.europa.eu/legal-content/EN/TXT/HTML/?uri=OJ%3AC_202504990
- https://csrc.nist.gov/pubs/sp/800/30/r1/final
- https://developer.android.com/training/testing/local-tests
