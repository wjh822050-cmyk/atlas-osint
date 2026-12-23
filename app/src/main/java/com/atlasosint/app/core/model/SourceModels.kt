package com.atlasosint.app.core.model

import java.net.URI
import java.time.Instant

/** A source ATLAS may inspect through declared public or authorized access. */
data class SourceDescriptor(
    val id: String,
    val name: String,
    val canonicalUrl: String,
    val kind: SourceKind,
    val languages: Set<String> = emptySet(),
    val accessMethods: Set<AccessMethod> = emptySet(),
    val accessStatus: AccessStatus = AccessStatus.UNKNOWN,
    val enabled: Boolean = true
) {
    init {
        require(id.isNotBlank()) { "Source id must not be blank" }
        require(name.isNotBlank()) { "Source name must not be blank" }
        require(canonicalUrl.isHttpUrl()) { "Source URL must use HTTP or HTTPS" }
    }
}

enum class SourceKind {
    WEBSITE, NEWS, SOCIAL, GOVERNMENT, RESEARCH, DATABASE,
    DOCUMENT_REPOSITORY, MEDIA, GEOSPATIAL, OTHER
}

enum class AccessMethod {
    API, RSS_ATOM, PUBLIC_WEB_PAGE, PUBLIC_DATASET, PUBLIC_FILE,
    OFFICIAL_PUBLIC_PLATFORM
}

enum class AccessStatus {
    PUBLIC, AUTHORIZED, RESTRICTED, UNKNOWN
}

data class SourceCandidate(
    val url: String,
    val discoveredAt: Instant,
    val discoveryMethod: String,
    val title: String? = null,
    val rationale: String? = null
) {
    init {
        require(url.isHttpUrl()) { "Candidate URL must use HTTP or HTTPS" }
        require(discoveryMethod.isNotBlank()) { "Discovery method must be recorded" }
    }
}

internal fun String.isHttpUrl(): Boolean = runCatching {
    val uri = URI(this)
    (uri.scheme.equals("https", ignoreCase = true) ||
        uri.scheme.equals("http", ignoreCase = true)) && !uri.host.isNullOrBlank()
}.getOrDefault(false)
