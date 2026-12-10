package com.atlasosint.app

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Parses common RSS/Atom publication timestamps and keeps storage sortable across time zones. */
internal object NewsPublicationTime {
    private val inputPatterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun parseEpochMillis(value: String): Long? {
        val input = value.trim()
        if (input.isEmpty()) return null
        inputPatterns.forEach { pattern ->
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val position = ParsePosition(0)
                val date = formatter.parse(input, position)
                if (date != null && position.index == input.length) return date.time
            } catch (_: IllegalArgumentException) {
                // Try the next known RSS/Atom timestamp format.
            }
        }
        return null
    }

    fun normalize(value: String): String {
        val epoch = parseEpochMillis(value) ?: return value.trim()
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(epoch))
    }

    fun display(value: String): String {
        val epoch = parseEpochMillis(value) ?: return value.trim().ifEmpty { "时间未提供" }
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return formatter.format(Date(epoch))
    }
}
