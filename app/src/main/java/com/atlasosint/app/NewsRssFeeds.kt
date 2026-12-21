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
    fun canonicalizeArticleLink(link: String): String {
        val uri = try { URI(link) } catch (_: Exception) { return link }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val belongsToSource = host == articleDomain || host.endsWith(".$articleDomain")
        if (sourceName == "纽约时报中文网" && uri.scheme == "https" && belongsToSource &&
            uri.path.orEmpty().isNotBlank() && !uri.path.orEmpty().startsWith("/rss")
        ) {
            // NYT RSS links carry tracking query parameters; remove them so
            // official and mirrored feeds deduplicate against the same article URL.
            return try {
                URI("https", uri.userInfo, uri.host, -1, uri.path, null, uri.fragment).toASCIIString()
            } catch (_: Exception) {
                link
            }
        }
        if (sourceName != "新华社" || uri.scheme != "http" || !belongsToSource) return link
        return try {
            URI("https", uri.userInfo, uri.host, -1, uri.path, uri.query, uri.fragment).toASCIIString()
        } catch (_: Exception) {
            link
        }
    }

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
            "纽约时报中文网" -> path.isNotBlank() && path != "/" && !path.startsWith("/rss")
            "德国之声中文网" -> path.startsWith("/zh/")
            "中央社" -> path.startsWith("/news/")
            "中央社（Focus Taiwan 英文）" -> path.isNotBlank() && path != "/"
            "新华社" -> Regex("^/(?:[A-Za-z0-9_-]+/)*20\\d{6}/[A-Fa-f0-9]{32}/c\\.html$").matches(path)
            "朝鲜日报中文网（FeedX 综合 RSS）" ->
                path == "/client/news/viw.asp" &&
                    Regex("(?:^|&)nNewsNumb=\\d+(?:&|$)").containsMatchIn(uri.rawQuery.orEmpty())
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

    // FeedX mirrors the Chinese edition and supplies full article bodies.
    // Register it first so URL-based deduplication keeps its richer content
    // when the same story also appears in the official summary feeds.
    private val nyTimesChineseFullText = NewsRssFeed(
        url = "https://feedx.net/rss/nytimes.xml",
        sourceName = "纽约时报中文网",
        articleDomain = "cn.nytimes.com"
    )

    // Official Chinese-edition RSS endpoints and its active FeedBurner mirror.
    // /rss/news.xml redirects to /rss.html, so only the canonical destination
    // is registered. Overlapping stories are deduplicated by canonical URL.
    private val nyTimesChinese = listOf(
        "https://cn.nytimes.com/rss/",
        "https://cn.nytimes.com/rss/zh-hant/",
        "https://cn.nytimes.com/rss.html",
        "https://feeds.feedburner.com/nytcn"
    ).map { url ->
        NewsRssFeed(url, "纽约时报中文网", "cn.nytimes.com")
    }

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

    // All 11 Chinese-language feeds listed by CNA on its official RSS page.
    private val cnaChinese = listOf(
        "https://feeds.feedburner.com/rsscna/politics",
        "https://feeds.feedburner.com/rsscna/intworld",
        "https://feeds.feedburner.com/rsscna/mainland",
        "https://feeds.feedburner.com/rsscna/finance",
        "https://feeds.feedburner.com/rsscna/technology",
        "https://feeds.feedburner.com/rsscna/lifehealth",
        "https://feeds.feedburner.com/rsscna/social",
        "https://feeds.feedburner.com/rsscna/local",
        "https://feeds.feedburner.com/rsscna/culture",
        "https://feeds.feedburner.com/rsscna/sport",
        "https://feeds.feedburner.com/rsscna/stars"
    ).map { url ->
        NewsRssFeed(url, "中央社", "cna.com.tw")
    }

    // CNA's English-language Focus Taiwan service also has a live RSS feed.
    private val focusTaiwanEnglish = NewsRssFeed(
        url = "https://feeds.feedburner.com/rsscna/engnews",
        sourceName = "中央社（Focus Taiwan 英文）",
        articleDomain = "focustaiwan.tw"
    )

    // Existing third-party aggregate RSS for the Chosun Ilbo Chinese site.
    // Keep it alongside generated section feeds so no currently available items are lost.
    private val chosunChineseFeedX = NewsRssFeed(
        url = "https://feedx.net/rss/chosun.xml",
        sourceName = "朝鲜日报中文网（FeedX 综合 RSS）",
        articleDomain = "cnnews.chosun.com"
    )

    // RSSHub generates this feed from CCTV News' current news category page.
    // It is a third-party-generated feed; article links remain on news.cctv.com.
    private val cctvNews = NewsRssFeed(
        url = "https://rsshub.app/cctv/news",
        sourceName = "央视新闻（RSSHub）",
        articleDomain = "news.cctv.com"
    )

    // The legacy official Xinhua RSS directory is stale. This live RSSHub route
    // reads Xinhua's current news listing and preserves original news.cn article links.
    // It is a third-party generated feed, not an official Xinhua RSS endpoint.
    private val xinhuaNews = NewsRssFeed(
        url = "https://rsshub.app/news/whxw",
        sourceName = "新华社",
        articleDomain = "news.cn"
    )

    val all: List<NewsRssFeed> =
        listOf(nyTimesChineseFullText) +
            VoARssFeeds.urls.map { url ->
                NewsRssFeed(url, "美国之音中文网", "voachinese.com")
            } + bbcChinese + nyTimesChinese + dwChinese + reutersFallback + apFallback +
            cnaChinese + focusTaiwanEnglish + xinhuaNews + cctvNews + chosunChineseFeedX

    fun sourceNameForArticleUrl(link: String): String {
        val uri = try { URI(link) } catch (_: Exception) { return "未知来源" }
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val path = uri.path.orEmpty()
        return when {
            (host == "bbc.com" || host.endsWith(".bbc.com") ||
                host == "bbc.co.uk" || host.endsWith(".bbc.co.uk")) &&
                path.startsWith("/zhongwen/") -> "BBC中文网"
            (host == "cn.nytimes.com" || host.endsWith(".cn.nytimes.com")) &&
                path.isNotBlank() && path != "/" && !path.startsWith("/rss") -> "纽约时报中文网"
            host == "voachinese.com" || host.endsWith(".voachinese.com") ->
                "美国之音中文网"
            (host == "dw.com" || host.endsWith(".dw.com")) && path.startsWith("/zh/") ->
                "德国之声中文网"
            (host == "cna.com.tw" || host.endsWith(".cna.com.tw")) && path.startsWith("/news/") ->
                "中央社"
            (host == "focustaiwan.tw" || host.endsWith(".focustaiwan.tw")) && path.isNotBlank() && path != "/" ->
                "中央社（Focus Taiwan 英文）"
            host == "news.google.com" && path.startsWith("/rss/articles/") ->
                "Google News RSS（来源以条目署名为准）"
            (host == "news.cn" || host.endsWith(".news.cn")) &&
                Regex("^/(?:[A-Za-z0-9_-]+/)*20\\d{6}/[A-Fa-f0-9]{32}/c\\.html$").matches(path) -> "新华社"
            (host == "cctv.cn" || host.endsWith(".cctv.cn") || host == "cctv.com" || host.endsWith(".cctv.com")) &&
                Regex("^/20\\d{2}/\\d{2}/\\d{2}/ART[A-Za-z0-9]+\\.shtml$").matches(path) -> "央视新闻"
            host == "cnnews.chosun.com" && path == "/client/news/viw.asp" ->
                "朝鲜日报中文网"
            else -> "未知来源"
        }
    }
}
