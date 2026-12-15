package com.atlasosint.app

internal enum class ArticleLinkStatus(val dbValue: String) {
    UNKNOWN("unknown"),
    AVAILABLE("available"),
    UNAVAILABLE("unavailable");

    companion object {
        fun fromDb(value: String?): ArticleLinkStatus =
            values().firstOrNull { it.dbValue == value } ?: UNKNOWN
    }
}
