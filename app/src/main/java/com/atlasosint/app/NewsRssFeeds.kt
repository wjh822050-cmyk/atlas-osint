package com.atlasosint.app

import java.net.URI

/**
 * Generic RSS entry parser model. No publisher or feed is configured here.
 * New sources must be added only after independent verification.
 */
internal data class NewsRssFeed(
    val url: String,
    val sourceName: String,
    private val articleDomain: String = ""
) {
    fun canonicalizeArticleLink(link: String): String = link

    fun acceptsArticleLink(link: String, sourceUrl: String? = null): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }
}

internal object NewsRssFeeds {
    val all: List<NewsRssFeed> = emptyList()

    fun sourceNameForArticleUrl(link: String): String = "未知来源"
}
