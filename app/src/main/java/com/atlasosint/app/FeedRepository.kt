package com.atlasosint.app

import android.content.Context
import java.util.concurrent.Executors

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
    private val lock = Any()

    fun clearLegacyXData(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(ITEMS)
            .remove(LEGACY_ITEMS)
            .apply()
    }

    fun readSaved(context: Context): List<FeedItem> =
        NtdPublicSourceRepository.readSaved(context) + NtdVideoSourceRepository.readSaved(context)

    fun refresh(context: Context): RefreshResult = synchronized(lock) {
        val previousCount = readSaved(context).size
        val executor = Executors.newFixedThreadPool(2)
        try {
            val articleTask = executor.submit<RefreshResult> {
                runCatching { NtdPublicSourceRepository.refresh(context) }
                    .getOrElse { RefreshResult(false, message = "NTD 文章采集异常：" + (it.message ?: "未知错误")) }
            }
            val videoTask = executor.submit<RefreshResult> {
                runCatching { NtdVideoSourceRepository.refresh(context) }
                    .getOrElse { RefreshResult(false, message = "NTD 视频采集异常：" + (it.message ?: "未知错误")) }
            }
            val articleResult = articleTask.get()
            val videoResult = videoTask.get()
            val total = readSaved(context).size
            val added = (total - previousCount).coerceAtLeast(0)
            val success = articleResult.success || videoResult.success
            val details = listOf(articleResult.message, videoResult.message)
                .filter { it.isNotBlank() }
                .joinToString("；")
            RefreshResult(success, added, details.ifBlank { "没有获取到新内容" })
        } finally {
            executor.shutdown()
        }
    }
}
