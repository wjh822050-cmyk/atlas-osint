package com.atlasosint.app.core.config

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persists the exact settings that will be used by a backend health check.
 * The check is not invoked unless the synchronous preference commit succeeds.
 */
internal suspend fun <T> saveConfigBeforeHealthCheck(
    configStore: AtlasConfigStore,
    config: AtlasRuntimeConfig,
    healthCheck: suspend () -> T
): T {
    withContext(Dispatchers.IO) { configStore.save(config) }
    return healthCheck()
}
