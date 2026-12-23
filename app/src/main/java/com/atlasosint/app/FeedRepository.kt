package com.atlasosint.app

import android.content.Context

data class FeedItem(
    val id: String,
    val account: String,
    val title: String,
    val link: String,
    val description: String,
    val publishedAt: Long
)
data class RefreshResult(val success: Boolean, val added: Int = 0, val message: String = "")

object FeedRepository {
    private const val PREFS = "public_feed"
    private const val ITEMS = "x_timeline_items"
    private const val LEGACY_ITEMS = "sentdefender_items"

    /** Removes every configured source and all locally cached source content. */
    fun clearAllSources(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(ITEMS)
            .remove(LEGACY_ITEMS)
            .apply()
    }

    fun readSaved(context: Context): List<FeedItem> = emptyList()

    /** Refresh scheduling remains available; with no sources configured it safely does no network work. */
    fun refresh(context: Context): RefreshResult {
        clearAllSources(context)
        return RefreshResult(false, 0, "全部信息来源已清空；刷新机制保留，当前没有启用的来源")
    }
}
