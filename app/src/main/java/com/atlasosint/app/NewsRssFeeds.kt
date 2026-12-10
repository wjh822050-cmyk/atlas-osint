package com.atlasosint.app

import java.net.URI
import java.util.Locale

/**
 * Public RSS subscriptions that can be consumed without BBC syndication credentials.
 * BBC's legacy section feeds are intentionally excluded: live checks returned archived
 * 2014 material. The current BBC Chinese homepage RSS is the maintained public feed.
 */
internal data class NewsRssFeed(
    val url: String,
    val sourceName: String,
    private val articleDomain: String
) {
    fun acceptsArticleLink(link: String): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return false }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val domainMatches = host == articleDomain || host.endsWith(".$articleDomain")
        if (uri.scheme != "https" || !domainMatches) return false
        return sourceName != "BBC中文网" || uri.path.orEmpty().startsWith("/zhongwen/")
    }
}

internal object NewsRssFeeds {
    private val bbcChinese = NewsRssFeed(
        url = "https://feeds.bbci.co.uk/zhongwen/simp/rss.xml",
        sourceName = "BBC中文网",
        articleDomain = "bbc.com"
    )

    val all: List<NewsRssFeed> =
        VoARssFeeds.urls.map { url ->
            NewsRssFeed(url, "美国之音中文网", "voachinese.com")
        } + bbcChinese

    fun sourceNameForArticleUrl(link: String): String {
        val uri = try { URI(link) } catch (_: Exception) { return "未知来源" }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        return if ((host == "bbc.com" || host.endsWith(".bbc.com") ||
                    host == "bbc.co.uk" || host.endsWith(".bbc.co.uk")) &&
            uri.path.orEmpty().startsWith("/zhongwen/")) {
            "BBC中文网"
        } else {
            "美国之音中文网"
        }
    }
}
