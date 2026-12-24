package com.atlasosint.app

internal data class LowyPublicItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long,
    val hasPublishedTime: Boolean
)

/**
 * Lowy Institute's published Terms of Use prohibit systematic copying/downloading
 * of site content without permission. Until an authorised feed/API or permission
 * is available, expose official source links only; do not crawl or mirror articles.
 */
internal object LowyCollector {
    private const val BASE = "https://www.lowyinstitute.org"

    val sources = listOf(
        "Lowy Institute·官方公开资源入口（仅导航）" to BASE
    )

    private val publicResources = listOf(
        Triple("研究总览与研究项目", "$BASE/research", "外交政策、国防安全、地区地缘政治、国际经济、气候能源与全球治理研究。"),
        Triple("全部出版物与研究报告", "$BASE/publications", "研究报告、政策简报、分析文章与数据快照的官方目录。"),
        Triple("国家、地区与议题目录", "$BASE/topics", "国家与地区、冲突战争、国防安全、外交、情报安全、贸易投资等主题入口。"),
        Triple("The Interpreter 时事评论", "$BASE/the-interpreter", "Lowy 专家及外部作者对国际事件的评论与分析。"),
        Triple("The Interpreter 历史档案", "$BASE/the-interpreter/archive", "历史评论文章目录。"),
        Triple("活动、会议与活动回放", "$BASE/events", "公开活动、政策讨论、会议和活动回放。"),
        Triple("公开视频与访谈", "$BASE/videos", "公开活动录像、专家访谈与研究解读。"),
        Triple("播客与音频节目", "$BASE/podcasts", "Conversations、Development Futures、Pacific Change Makers 等节目入口。"),
        Triple("专家演讲", "$BASE/speeches", "Lowy 专家公开演讲及相关材料。"),
        Triple("外部发表与媒体提及", "$BASE/external-publications", "Lowy 专家在其他媒体发表的文章及公开报道目录。"),
        Triple("新闻办公室与媒体声明", "$BASE/newsroom", "媒体声明、专家评论联络与新闻发布。"),
        Triple("研究项目与机构计划", "$BASE/research/programs-projects", "中国与东亚、国际安全、东南亚、太平洋岛国等研究项目。"),
        Triple("专家与人员目录", "$BASE/people", "研究人员、专家及机构人员公开资料。"),
        Triple("亚洲实力指数", "$BASE/asia-power-index", "亚洲国家与地区实力、资源、影响力及年度变化研究。"),
        Triple("亚洲实力指数交互数据平台", "https://power.lowyinstitute.org/", "亚洲实力指数排名、指标、国家比较和历史数据交互平台。"),
        Triple("Lowy Institute 民意调查", "$BASE/lowy-institute-poll", "澳大利亚公众对外交政策与国际事务的民意调查。"),
        Triple("太平洋援助地图", "$BASE/pacific-aid-map", "太平洋地区援助与发展资金信息项目。"),
        Triple("东南亚援助地图", "$BASE/southeast-asia-aid-map", "东南亚地区援助与发展资金信息项目。"),
        Triple("全球外交指数", "$BASE/global-diplomacy-index", "全球外交网络与各国外交存在情况研究。"),
        Triple("东南亚影响力指数", "$BASE/southeast-asia-influence-index", "东南亚地区国家影响力相关研究与数据项目。"),
        Triple("Lowy Institute 使用条款", "$BASE/terms-use", "核对网站内容使用、复制、下载与存储限制。"),
        Triple("The Interpreter 内容条款", "$BASE/interpreter-terms-use-content-supply-terms", "核对评论栏目单独适用的内容与使用限制。")
    )

    fun fetch(sourceName: String, sourceUrl: String): List<LowyPublicItem> =
        publicResources.map { (title, link, description) ->
            LowyPublicItem(
                title = "Lowy Institute｜$title",
                link = link,
                summary = "$description 这是官方导航入口，不代表已自动采集该栏目文章或数据全文。",
                publishedAt = 0L,
                hasPublishedTime = false
            )
        }
}
