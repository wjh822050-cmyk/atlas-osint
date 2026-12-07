package com.atlasosint.app.core.config

import android.content.Context
import java.net.URI

data class AtlasRuntimeConfig(
    val apiBaseUrl: String? = null,
    val connectTimeoutMillis: Int = 10_000,
    val readTimeoutMillis: Int = 15_000,
    val maxNetworkRetries: Int = 3
)

/** Centralized, non-secret runtime settings. API keys and credentials are never stored here. */
class AtlasConfigStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun load(): AtlasRuntimeConfig = AtlasRuntimeConfig(
        apiBaseUrl = preferences.getString(KEY_API_BASE_URL, null),
        connectTimeoutMillis = preferences.getInt(KEY_CONNECT_TIMEOUT, DEFAULT_CONNECT_TIMEOUT),
        readTimeoutMillis = preferences.getInt(KEY_READ_TIMEOUT, DEFAULT_READ_TIMEOUT),
        maxNetworkRetries = preferences.getInt(KEY_MAX_RETRIES, DEFAULT_MAX_RETRIES)
    )

    @Synchronized
    fun save(config: AtlasRuntimeConfig) {
        require(config.connectTimeoutMillis in MIN_TIMEOUT..MAX_TIMEOUT) {
            "Connect timeout must be between 1 and 60 seconds"
        }
        require(config.readTimeoutMillis in MIN_TIMEOUT..MAX_TIMEOUT) {
            "Read timeout must be between 1 and 60 seconds"
        }
        require(config.maxNetworkRetries in 0..MAX_RETRIES) {
            "Network retries must be between 0 and 5"
        }
        val normalizedUrl = config.apiBaseUrl?.trim()?.takeIf { it.isNotEmpty() }?.let(::validateBaseUrl)
        val persisted = preferences.edit().apply {
            if (normalizedUrl == null) remove(KEY_API_BASE_URL) else putString(KEY_API_BASE_URL, normalizedUrl)
            putInt(KEY_CONNECT_TIMEOUT, config.connectTimeoutMillis)
            putInt(KEY_READ_TIMEOUT, config.readTimeoutMillis)
            putInt(KEY_MAX_RETRIES, config.maxNetworkRetries)
        }.commit()
        check(persisted) { "Failed to persist runtime configuration" }
    }

    private fun validateBaseUrl(value: String): String {
        require(value.length <= 2048 && !value.any(Char::isWhitespace)) {
            "API base URL is invalid"
        }
        val uri = runCatching { URI(value) }
            .getOrElse { throw IllegalArgumentException("API base URL is invalid") }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        val isLocalDevelopmentHost = host in setOf("localhost", "127.0.0.1", "10.0.2.2")
        require((scheme == "https" || (scheme == "http" && isLocalDevelopmentHost)) && !host.isNullOrBlank()) {
            "API base URL must use HTTPS except for local development hosts"
        }
        require(uri.rawUserInfo == null && uri.query == null && uri.fragment == null) {
            "API base URL must not contain credentials, query, or fragment"
        }
        return value.trimEnd('/')
    }

    companion object {
        private const val PREFERENCES_NAME = "atlas_runtime_config"
        private const val KEY_API_BASE_URL = "api_base_url"
        private const val KEY_CONNECT_TIMEOUT = "connect_timeout_ms"
        private const val KEY_READ_TIMEOUT = "read_timeout_ms"
        private const val KEY_MAX_RETRIES = "max_network_retries"
        private const val DEFAULT_CONNECT_TIMEOUT = 10_000
        private const val DEFAULT_READ_TIMEOUT = 15_000
        private const val DEFAULT_MAX_RETRIES = 3
        private const val MIN_TIMEOUT = 1_000
        private const val MAX_TIMEOUT = 60_000
        private const val MAX_RETRIES = 5
    }
}
