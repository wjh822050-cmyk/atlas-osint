package com.atlasosint.app

import java.net.URI
import java.util.Locale

/**
 * Public BBC Chinese RSS currently maintained without syndication credentials.
 * The old section-specific RSS URLs are no longer live; the current homepage feed
 * covers the BBC Chinese site's news stream. The former simplified URL redirects
 * to the canonical Traditional Chinese feed, so it is not registered separately.
 */
internal data class NewsRssFeed(
    val url: String,
    val sourceName: String,
    private val articleDomain: String
) {
    fun acceptsArticleLink(link: String, sourceUrl: String? = null): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return false }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        if (uri.scheme != "https") return false
        if (sourceName == "路透社（Google News RSS）" || sourceName == "美联社（Google News RSS）") {
            val source = try { URI(sourceUrl.orEmpty()) } catch (_: Exception) { return false }
            val sourceHost = source.host.orEmpty().lowercase(Locale.ROOT)
            val expectedSourceHost = when (sourceName) {
                "路透社（Google News RSS）" -> "reuters.com"
                "美联社（Google News RSS）" -> "apnews.com"
                else -> return false
            }
            val attributedToExpectedSource = source.scheme == "https" &&
                (sourceHost == expectedSourceHost || sourceHost.endsWith(".$expectedSourceHost"))
            return attributedToExpectedSource && host == "news.google.com" &&
                uri.path.startsWith("/rss/articles/")
        }
        val domainMatches = host == articleDomain || host.endsWith(".$articleDomain")
        if (!domainMatches) return false
        val path = uri.path.orEmpty()
        return when (sourceName) {
            "BBC中文网" -> path.startsWith("/zhongwen/")
            "德国之声中文网" -> path.startsWith("/zh/")
            else -> true
        }
    }
}

internal object NewsRssFeeds {
    private val bbcChinese = NewsRssFeed(
        url = "https://feeds.bbci.co.uk/zhongwen/trad/rss.xml",
        sourceName = "BBC中文网",
        articleDomain = "bbc.com"
    )

    // DW's official Chinese feeds: comprehensive stream plus every currently
    // verified active editorial section. Overlapping articles are deduplicated
    // by canonical article URL during refresh.
    private val dwChinese = listOf(
        "https://rss.dw.com/rdf/rss-chi-all",
        "https://rss.dw.com/rdf/rss-chi-press",
        "https://rss.dw.com/rdf/rss-chi-cul",
        "https://rss.dw.com/rdf/rss-chi-eco",
        "https://rss.dw.com/rdf/rss-chi-sci"
    ).map { url ->
        NewsRssFeed(url, "德国之声中文网", "dw.com")
    }

    // Reuters has no public unauthenticated API/RSS. Use Google News as a clearly
    // labelled fallback, accepting entries only when their source URL is Reuters.
    private val reutersFallback = NewsRssFeed(
        url = "https://news.google.com/rss/search?q=site%3Areuters.com&hl=en-US&gl=US&ceid=US%3Aen",
        sourceName = "路透社（Google News RSS）",
        articleDomain = "reuters.com"
    )

    // AP Media API is the preferred licensed integration. Without AP credentials,
    // use Google News RSS restricted to AP's own domain and verify <source url>.
    private val apFallback = NewsRssFeed(
        url = "https://news.google.com/rss/search?q=site%3Aapnews.com&hl=en-US&gl=US&ceid=US%3Aen",
        sourceName = "美联社（Google News RSS）",
        articleDomain = "apnews.com"
    )

    val all: List<NewsRssFeed> =
        VoARssFeeds.urls.map { url ->
            NewsRssFeed(url, "美国之音中文网", "voachinese.com")
        } + bbcChinese + dwChinese + reutersFallback + apFallback

    fun sourceNameForArticleUrl(link: String): String {
        val uri = try { URI(link) } catch (_: Exception) { return "未知来源" }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val path = uri.path.orEmpty()
        return when {
            (host == "bbc.com" || host.endsWith(".bbc.com") ||
                host == "bbc.co.uk" || host.endsWith(".bbc.co.uk")) &&
                path.startsWith("/zhongwen/") -> "BBC中文网"
            host == "voachinese.com" || host.endsWith(".voachinese.com") ->
                "美国之音中文网"
            (host == "dw.com" || host.endsWith(".dw.com")) && path.startsWith("/zh/") ->
                "德国之声中文网"
            host == "news.google.com" && path.startsWith("/rss/articles/") ->
                "Google News RSS（来源以条目署名为准）"
            else -> "未知来源"
        }
    }
}
