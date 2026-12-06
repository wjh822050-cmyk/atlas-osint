package com.atlasosint.app

import android.content.Context
import com.atlasosint.app.core.config.AtlasConfigStore
import com.atlasosint.app.core.config.AtlasRuntimeConfig
import com.atlasosint.app.core.network.AtlasHttpClient
import com.atlasosint.app.core.network.AtlasHttpResponse
import com.atlasosint.app.core.network.AtlasHttpStatusException
import com.atlasosint.app.core.network.AtlasHttpTransport
import com.atlasosint.app.core.network.RetryPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AtlasHttpClientTest {
    private lateinit var configStore: AtlasConfigStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("atlas_runtime_config", Context.MODE_PRIVATE)
            .edit().clear().commit()
        configStore = AtlasConfigStore(context)
        configStore.save(AtlasRuntimeConfig(apiBaseUrl = "https://api.example.org"))
    }

    @Test
    fun retriesTemporaryConnectionLossAndUsesConfiguredTimeouts() = runBlocking {
        var attempts = 0
        var requestedUrl: URL? = null
        var connectTimeout = 0
        var readTimeout = 0
        val transport = AtlasHttpTransport { url, connect, read ->
            attempts += 1
            requestedUrl = url
            connectTimeout = connect
            readTimeout = read
            if (attempts < 3) throw SocketTimeoutException("temporary network timeout")
            AtlasHttpResponse(200, """{"status":"ready","database":"available"}""")
        }
        configStore.save(
            AtlasRuntimeConfig(
                apiBaseUrl = "https://api.example.org",
                connectTimeoutMillis = 12_000,
                readTimeoutMillis = 24_000,
                maxNetworkRetries = 3
            )
        )
        val client = AtlasHttpClient(
            configStore = configStore,
            transport = transport,
            retryPolicyFactory = { retries ->
                RetryPolicy(maxRetries = retries, initialDelayMillis = 0, maxDelayMillis = 0)
            }
        )

        val response = client.get("/health/ready")

        assertEquals(3, attempts)
        assertEquals("https://api.example.org/health/ready", requestedUrl.toString())
        assertEquals(12_000, connectTimeout)
        assertEquals(24_000, readTimeout)
        assertEquals(200, response.statusCode)
        assertEquals(true, response.body.contains("ready"))
    }

    @Test
    fun doesNotRetryHttpErrorResponses() = runBlocking {
        var attempts = 0
        val client = AtlasHttpClient(
            configStore = configStore,
            transport = AtlasHttpTransport { _, _, _ ->
                attempts += 1
                AtlasHttpResponse(503, """{"detail":"unavailable"}""")
            },
            retryPolicyFactory = { retries ->
                RetryPolicy(maxRetries = retries, initialDelayMillis = 0, maxDelayMillis = 0)
            }
        )

        val failure = runCatching { client.get("/health/ready") }.exceptionOrNull()

        assertEquals(1, attempts)
        assertEquals(503, (failure as AtlasHttpStatusException).statusCode)
    }

    @Test
    fun rejectsAbsolutePathsAndDoesNotAllowUnconfiguredRemoteCalls() = runBlocking {
        val client = AtlasHttpClient(configStore)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { client.get("https://other.example/path") }
        }

        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("atlas_runtime_config", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val unconfigured = AtlasHttpClient(AtlasConfigStore(context))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { unconfigured.get("/health/ready") }
        }
        Unit
    }
}
