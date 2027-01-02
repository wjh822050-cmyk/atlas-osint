package com.atlasosint.app

internal data class NewsFeed(val name: String, val url: String)

internal object NewsFeedCatalog {
    val feeds: List<NewsFeed> = emptyList()
}
