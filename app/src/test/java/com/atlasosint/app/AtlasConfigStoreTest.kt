package com.atlasosint.app

import android.content.Context
import com.atlasosint.app.core.config.AtlasConfigStore
import com.atlasosint.app.core.config.AtlasRuntimeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AtlasConfigStoreTest {
    @Before
    fun clearConfig() {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("atlas_runtime_config", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun savesAndLoadsNonSecretRuntimeConfiguration() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("atlas_runtime_config", Context.MODE_PRIVATE).edit().clear().commit()
        val store = AtlasConfigStore(context)
        val config = AtlasRuntimeConfig(
            apiBaseUrl = "https://api.example.org/",
            connectTimeoutMillis = 12_000,
            readTimeoutMillis = 20_000,
            maxNetworkRetries = 4
        )
        store.save(config)
        assertEquals(AtlasRuntimeConfig("https://api.example.org", 12_000, 20_000, 4), store.load())
    }

    @Test
    fun rejectsCredentialsAndInvalidUrlsInApiBaseUrl() {
        val store = AtlasConfigStore(RuntimeEnvironment.getApplication())
        assertThrows(IllegalArgumentException::class.java) {
            store.save(AtlasRuntimeConfig(apiBaseUrl = "https://user:password@example.org"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.save(AtlasRuntimeConfig(apiBaseUrl = "javascript:alert(1)"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.save(AtlasRuntimeConfig(apiBaseUrl = "http://api.example.org"))
        }
        assertNull(store.load().apiBaseUrl)
    }

    @Test
    fun rejectsOutOfRangeTimeoutsAndRetryCounts() {
        val store = AtlasConfigStore(RuntimeEnvironment.getApplication())
        assertThrows(IllegalArgumentException::class.java) {
            store.save(AtlasRuntimeConfig(connectTimeoutMillis = 10))
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.save(AtlasRuntimeConfig(maxNetworkRetries = 99))
        }
    }
}
