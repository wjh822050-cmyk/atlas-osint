package com.atlasosint.app

/** Provenance/coverage of text supplied to the local impact engine. RSS is not verified full text. */
enum class ArticleContentCoverage(val dbValue: String) {
    WEBPAGE_FULL_TEXT("webpage_full_text"),
    RSS_SYNDICATED("rss_syndicated"),
    SUMMARY_ONLY("summary_only"),
    UNKNOWN("unknown");

    companion object {
        fun fromDb(value: String?): ArticleContentCoverage =
            values().firstOrNull { it.dbValue == value } ?: UNKNOWN
    }
}
