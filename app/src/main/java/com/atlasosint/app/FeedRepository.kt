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

/**
 * Source-neutral timeline storage.
 *
 * The previous implementation was an X-only collector with two hard-coded
 * accounts and third-party RSS mirrors. That collector has been removed.
 * A source adapter must be explicitly configured before refresh can collect
 * public information; never silently fall back to personal X subscriptions.
 */
object FeedRepository {
    fun readSaved(context: Context): List<FeedItem> = emptyList()

    fun refresh(context: Context): RefreshResult =
        RefreshResult(false, message = "暂无已配置的公开信息来源；未执行采集")
}
