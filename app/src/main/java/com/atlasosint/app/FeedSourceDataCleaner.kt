package com.atlasosint.app

import android.content.Context

/**
 * One-time cleanup of locally cached source records and crawl progress.
 * The JobScheduler jobs and refresh implementation are intentionally untouched.
 */
object FeedSourceDataCleaner {
    private const val MARKER_PREFS = "atlas_source_cleanup"
    private const val MARKER_KEY = "all_source_records_cleared_v1"

    private val sourcePreferenceFiles = listOf(
        "public_feed",                 // X timeline + legacy account cache
        "presidential_public_feed",    // Ukraine Presidency
        "rand_public_feed",            // RAND
        "observer_public_feed",        // Observer
        "isw_public_feed",             // ISW
        "ntd_multilingual_public",     // NTD
        "reuters_public_sources"       // Reuters
    )

    @Synchronized
    fun clearOnce(context: Context) {
        val app = context.applicationContext
        val marker = app.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE)
        if (marker.getBoolean(MARKER_KEY, false)) return

        val cleared = sourcePreferenceFiles.all { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        if (cleared) {
            marker.edit().putBoolean(MARKER_KEY, true).commit()
        }
    }
}
