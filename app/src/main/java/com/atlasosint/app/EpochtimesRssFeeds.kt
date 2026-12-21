package com.atlasosint.app

/**
 * First-party simplified-Chinese Epoch Times RSS feeds.
 *
 * The site publishes section feeds under /gb/xml/*.rss. The site URLs redirect
 * to feed.epochtimes.com, while entries retain their original epochtimes.com/gb
 * article URLs. All URLs below were checked for non-empty RSS items before
 * registration. Overlapping articles are deduplicated by canonical article URL.
 */
internal object EpochtimesRssFeeds {
    private const val SOURCE_NAME = "大纪元时报"
    private const val BASE = "https://www.epochtimes.com/gb/xml/"

    private data class Section(val id: String, val name: String)

    // Main news, editorial, topic, culture, lifestyle and regional sections.
    private val mainSections = listOf(
        Section("nsc413", "大陆新闻"),
        Section("nsc412", "美国新闻"),
        Section("nsc418", "国际要闻"),
        Section("ncid1349362", "香港"),
        Section("ncid1184623", "台湾"),
        Section("nsc414", "台湾要闻"),
        Section("nccomment", "评论"),
        Section("nf1191090", "最新专题"),
        Section("instant-news", "即时新闻"),
        Section("nsc419", "科技新闻"),
        Section("nsc420", "财经消息"),
        Section("ncyule", "娱乐"),
        Section("nsc2007", "文化网"),
        Section("nsc2008", "生活"),
        Section("ncChineseCommunity", "各地分网")
    )

    // Mainland China sub-sections.
    private val mainlandSections = listOf(
        Section("ncid277", "大陆政治"),
        Section("ncid278", "中国人权"),
        Section("ncid279", "群体事件"),
        Section("ncid280", "天灾人祸"),
        Section("ncid281", "科教文化"),
        Section("ncid282", "社会万象"),
        Section("ncid283", "中国经济"),
        Section("ncid2420", "网闻禁闻")
    )

    // United States sub-sections.
    private val unitedStatesSections = listOf(
        Section("ncid1078158", "美国经济"),
        Section("ncid1078159", "美国政治"),
        Section("ncid1078160", "美国社会"),
        Section("ncid1078161", "美国教育"),
        Section("ncid1078162", "美国华人"),
        Section("ncid1078163", "美国移民")
    )

    // Taiwan sub-sections.
    private val taiwanSections = listOf(
        Section("ncid1184667", "中国"),
        Section("ncid1184669", "财经"),
        Section("ncid1184670", "产业"),
        Section("ncid1184671", "两岸"),
        Section("ncid1184675", "地方"),
        Section("ncid1184676", "科技")
    )

    val all: List<NewsRssFeed> =
        (mainSections + mainlandSections + unitedStatesSections + taiwanSections).map { section ->
            NewsRssFeed(
                url = BASE + section.id + ".rss",
                sourceName = SOURCE_NAME,
                articleDomain = "epochtimes.com"
            )
        }
}
