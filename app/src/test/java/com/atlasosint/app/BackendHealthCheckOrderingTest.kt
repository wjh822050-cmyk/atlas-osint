package com.atlasosint.app

import android.content.Context
import com.atlasosint.app.core.config.AtlasConfigStore
import com.atlasosint.app.core.config.AtlasRuntimeConfig
import com.atlasosint.app.core.config.saveConfigBeforeHealthCheck
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackendHealthCheckOrderingTest {
    @Before
    fun clearConfig() {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("atlas_runtime_config", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun healthCheckRunsOnlyAfterConfigHasBeenPersisted() = runBlocking {
        val store = AtlasConfigStore(RuntimeEnvironment.getApplication())
        val config = AtlasRuntimeConfig(
            apiBaseUrl = "https://api.example.org",
            connectTimeoutMillis = 12_000,
            readTimeoutMillis = 18_000,
            maxNetworkRetries = 2
        )
        var healthCheckCalled = false

        val result = saveConfigBeforeHealthCheck(store, config) {
            healthCheckCalled = true
            assertEquals(config, store.load())
            "healthy"
        }

        assertTrue(healthCheckCalled)
        assertEquals("healthy", result)
    }

    @Test
    fun healthCheckDoesNotRunWhenConfigCannotBeSaved() = runBlocking {
        val store = AtlasConfigStore(RuntimeEnvironment.getApplication())
        val invalidConfig = AtlasRuntimeConfig(connectTimeoutMillis = 100)
        var healthCheckCalled = false

        try {
            saveConfigBeforeHealthCheck(store, invalidConfig) {
                healthCheckCalled = true
            }
            throw AssertionError("Expected invalid configuration to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: invalid settings must stop the flow before the network check.
        }

        assertFalse(healthCheckCalled)
    }
}
