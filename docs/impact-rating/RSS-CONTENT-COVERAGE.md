# RSS 正文覆盖与网页正文补充（2026-12-15）

## 实测结论
前台 MainActivity 和后台 NewsRefreshWorker 都直接解析订阅源 XML；它们不会跟随每条新闻链接下载正文网页。旧解析器把 description、summary、content 和 content:encoded 混为同一字段，并把最长的一段同时作为正文候选和摘要。因此 RSS 摘要可能被误当成全文。

对当前订阅源做了实时抽样：
- BBC 中文 RSS：38 个条目、39 个 description 元素，没有 content:encoded 或 Atom content。抽样新闻网页约 4.7 KB Markdown。Feed: https://feeds.bbci.co.uk/zhongwen/trad/rss.xml；Article: https://www.bbc.com/zhongwen/articles/cqevrm89mlyro/trad
- 德国之声中文 RSS：54 个条目、56 个 description 元素，没有 content:encoded 或 content。抽样新闻网页约 5.4 KB Markdown；RSS 条目提供简短摘要。Feed: https://rss.dw.com/rdf/rss-chi-all；Article: https://www.dw.com/zh/最高五万欧元：大众以高额遣散费鼓励员工离职/a-80202984
- 中央社政治 RSS：20 个条目、21 个 description 元素，没有 content:encoded 或 content。抽样新闻网页约 1.5 KB Markdown，网页包含 RSS 摘要之外的后续段落。Feed: https://feeds.feedburner.com/rsscna/politics；Article: https://www.cna.com.tw/news/aipl/202612140281.aspx

三个实测样本都不能作为“已取得全文”的证据。RSS 字段即使叫 content:encoded，也只能标记为订阅源提供的内容，不能据此认定完整。

## 当前实现
- 前台和 WorkManager 共用 `NewsRssArticleParser`，并共用 `NewsSourceCatalog` 新闻来源目录。
- description / summary 只作为摘要；content:encoded / Atom content 标记为 RSS syndicated 内容，不自动认定为网页全文。
- `ArticlePageFetcher` 只接受已登记来源的 HTTPS 原文文章 URL；VOA、BBC、DW、中央社、央视、新华社、朝鲜日报等来源按各自文章 URL 规则校验。
- 自动重定向关闭；每次读取 Location 后重新校验 HTTPS、域名和文章路径。最多跟随 2 次重定向。
- 连接超时 4 秒、读取超时 6 秒、响应体上限 1 MiB；只处理 HTML/XHTML。
- 使用 jsoup 从文章正文区域提取文本，移除脚本、导航、页脚、广告和推荐区；正文至少 180 字符且包含至少两个句末标点，否则判定提取失败。
- 每轮最多补充 3 篇待处理报道，失败后 24 小时再尝试；失败时保留 RSS 摘要/供稿内容，不覆盖为“全文”。
- 数据库升级到 v13，持久化 `content_fetch_attempted_at`、`content_coverage`、`link_status` 和 `link_checked_at`；成功正文标记 `webpage_full_text`，原文 URL 同时作为正文来源地址保存。
- 只有 HTTP 404/410 会把报道软隐藏；不会删除文章或类别归档。每 7 天复核一次，若恢复为 HTTP 200 则重新显示；超时、403、429 等临时错误保留当前可见状态。
- 新增测试覆盖白名单、越权重定向、允许重定向、HTTP 错误、超时、非 HTML、超大响应、空/低质量正文和数据库队列冷却。

## 当前限制
- 这是受限的最佳努力正文补充，不保证每条报道都能取得网页全文；付费墙、反爬、地区限制、JS 动态加载或源站改版都可能导致回退到 RSS 内容。
- 每轮最多处理 3 篇，历史归档会逐批补充；正文失败项至少间隔 24 小时再试。链接状态每 7 天复核，隐藏记录仍保留在本地数据库。
- 正文质量规则是确定性启发式，仍需通过真实来源抽样持续校准。
