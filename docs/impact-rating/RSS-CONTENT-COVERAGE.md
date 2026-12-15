# RSS 正文覆盖检查（2026-12-15）

## 实测结论
前台 MainActivity 和后台 NewsRefreshWorker 都直接解析订阅源 XML；它们不会跟随每条新闻链接下载正文网页。旧解析器把 description、summary、content 和 content:encoded 混为同一字段，并把最长的一段同时作为正文候选和摘要。因此 RSS 摘要可能被误当成全文。

对当前订阅源做了实时抽样：
- BBC 中文 RSS：38 个条目、39 个 description 元素，没有 content:encoded 或 Atom content。抽样新闻网页约 4.7 KB Markdown。Feed: https://feeds.bbci.co.uk/zhongwen/trad/rss.xml；Article: https://www.bbc.com/zhongwen/articles/cqevrm89mlyro/trad
- 德国之声中文 RSS：54 个条目、56 个 description 元素，没有 content:encoded 或 content。抽样新闻网页约 5.4 KB Markdown；RSS 条目提供简短摘要。Feed: https://rss.dw.com/rdf/rss-chi-all；Article: https://www.dw.com/zh/最高五万欧元：大众以高额遣散费鼓励员工离职/a-80202984
- 中央社政治 RSS：20 个条目、21 个 description 元素，没有 content:encoded 或 content。抽样新闻网页约 1.5 KB Markdown，网页包含 RSS 摘要之外的后续段落。Feed: https://feeds.feedburner.com/rsscna/politics；Article: https://www.cna.com.tw/news/aipl/202612140281.aspx

三个实测样本都不能作为“已取得全文”的证据。RSS 字段即使叫 content:encoded，也只能标记为订阅源提供的内容，不能据此认定完整。

## 本次代码调整
- 前台与 WorkManager 统一使用同一 RSS 解析器。
- description / summary 只作为摘要来源；content:encoded / Atom content 才作为独立的订阅源正文候选。
- 增加 contentCoverage：summary_only、rss_syndicated、unknown。没有网页全文抓取与验证流程，因此不会标记为已验证全文。
- 数据库版本升级到 11，持久化覆盖状态；旧数据迁移为 unknown，不猜测其完整性。
- 增加真实 SQLiteOpenHelper 的 Robolectric 集成测试：压缩保存 → 分类读取 → 正文还原 → 本地评级。

## 仍未实现
订阅源没有提供正文时，应用仍只拥有摘要。真正获取全文需要后续增加受限、可取消、带超时和来源白名单的网页正文提取流程，并保留 RSS 摘要作为回退；本次没有擅自增加网络抓取行为。