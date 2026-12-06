package com.atlasosint.app

import java.net.URI
import java.net.URISyntaxException

object EvidenceUrlValidator {
    fun isValidHttpUrl(value: String): Boolean {
        val candidate = value.trim()
        if (candidate.isEmpty() || candidate.any { it.isWhitespace() }) return false
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            (scheme == "http" || scheme == "https") &&
                !uri.host.isNullOrBlank() &&
                uri.rawAuthority != null &&
                uri.port in -1..65535 &&
                !uri.rawAuthority.endsWith(":")
        } catch (_: URISyntaxException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
