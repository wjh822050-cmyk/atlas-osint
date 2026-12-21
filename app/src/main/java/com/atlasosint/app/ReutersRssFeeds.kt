package com.atlasosint.app

/**
 * Reuters section feeds generated from Google News RSS search.
 *
 * Reuters discontinued its public unauthenticated RSS service. These are
 * independently registered, self-managed RSS endpoints restricted to
 * reuters.com. Google News supplies the RSS envelope and source attribution;
 * article links remain Google News redirects until opened by the user.
 */
internal object ReutersRssFeeds {
    private const val SOURCE_NAME = "路透社（Google News RSS）"
    private const val BASE = "https://news.google.com/rss/search?q="
    private const val EDITION = "&hl=en-US&gl=US&ceid=US%3Aen"

    private data class Section(val name: String, val window: String, val path: String = "")

    // Complete set of currently documented Reuters editorial sections.
    private val sections = listOf(
        Section("国际综合", "24h", "/world"),
        Section("欧洲", "7d", "/world/europe"),
        Section("英国", "7d", "/world/uk"),
        Section("亚太", "24h", "/world/asia-pacific"),
        Section("中国", "7d", "/world/china"),
        Section("印度", "7d", "/world/india"),
        Section("中东", "7d", "/world/middle-east"),
        Section("非洲", "7d", "/world/africa"),
        Section("美洲", "7d", "/world/americas"),
        Section("美国", "7d", "/world/us"),
        Section("美国政治", "7d", "/world/us+politics"),
        Section("法律", "24h", "/legal"),
        Section("商业", "24h", "/business"),
        Section("能源", "24h", "/business/energy"),
        Section("金融", "7d", "/business/finance"),
        Section("医疗与制药", "7d", "/business/healthcare-pharmaceuticals"),
        Section("汽车与交通", "7d", "/business/autos-transportation"),
        Section("航空航天与国防", "7d", "/business/aerospace-defense"),
        Section("环境", "7d", "/business/environment"),
        Section("零售与消费", "7d", "/business/retail-consumer"),
        Section("媒体与电信", "7d", "/business/media-telecom"),
        Section("市场", "7d", "/markets+-site:reuters.com/markets/companies+-site:reuters.com/markets/quote"),
        Section("Breakingviews评论", "7d", "/commentary/breakingviews"),
        Section("科技", "7d", "/technology"),
        Section("科学", "7d", "/science"),
        Section("体育", "24h", "/sports"),
        Section("生活方式", "7d", "/lifestyle"),
        Section("可持续发展", "7d", "/sustainability"),
        Section("事实核查", "7d", "/fact-check")
    )

    val all: List<NewsRssFeed> = sections.map { section ->
        val query = "when:${section.window}+site:reuters.com${section.path}"
            .replace(":", "%3A")
        NewsRssFeed(
            url = BASE + query + EDITION,
            sourceName = SOURCE_NAME,
            articleDomain = "reuters.com"
        )
    }
}
