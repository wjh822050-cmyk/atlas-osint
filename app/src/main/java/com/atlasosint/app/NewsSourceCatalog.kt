package com.atlasosint.app

/** One canonical list of every source consumed by both foreground and background refresh. */
internal sealed class NewsSource {
    data class Rss(val feed: NewsRssFeed) : NewsSource()
    data class ChosunSection(val section: ChosunSectionSource) : NewsSource()
    data class GeneratedSection(val section: GeneratedNewsSectionSource) : NewsSource()
}

internal object NewsSourceCatalog {
    val all: List<NewsSource> = buildList {
        NewsRssFeeds.all.forEach { add(NewsSource.Rss(it)) }
        ChosunChineseSectionFeeds.all.forEach { add(NewsSource.ChosunSection(it)) }
        GeneratedNewsSectionFeeds.all.forEach { add(NewsSource.GeneratedSection(it)) }
    }
}
