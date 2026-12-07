package com.atlasosint.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EuDataClientTest {
    private val fixture = """
        {
          "success": true,
          "result": {
            "count": 2,
            "results": [
              {
                "id": "dataset-123",
                "name": "european-climate",
                "title": "European Climate Dataset",
                "metadata_modified": "2026-11-15T10:00:00Z",
                "notes": "European climate observations",
                "organization": {"title": "European Environment Agency"}
              },
              {
                "id": "water-quality",
                "name": "water-quality",
                "title": "European Water Quality",
                "metadata_modified": "2026-10-20T09:00:00Z",
                "notes": "Water quality monitoring"
              },
              {
                "id": "duplicate",
                "name": "european-climate",
                "title": "Duplicate"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesCkanCatalogueMetadataAndDeduplicatesResults() {
        val results = EuDataClient().parseResponse(fixture)
        assertEquals(2, results.size)
        assertEquals("European Climate Dataset", results.first().title)
        assertEquals("European Environment Agency", results.first().publisher)
        assertEquals("2026-11-15T10:00:00Z", results.first().modifiedAt)
        assertEquals("European climate observations", results.first().excerpt)
        assertEquals("https://data.europa.eu/data/datasets/european-climate", results.first().url)
        assertEquals("data.europa.eu", results.first().sourceName)
        assertEquals(64, results.first().contentHash.length)
    }

    @Test
    fun requestsOfficialReadOnlyEuCatalogueAndBoundsResults() = runBlocking {
        var requested: URL? = null
        val client = EuDataClient(
            transport = EuDataHttpTransport { url, connect, read ->
                requested = url
                assertEquals(8_000, connect)
                assertEquals(8_000, read)
                EuDataHttpResponse(200, fixture)
            }
        )
        val results = client.search(" climate change ", limit = 5)
        assertEquals(2, results.size)
        assertTrue(requested.toString().startsWith("https://data.europa.eu/api/hub/search/ckan/package_search?"))
        assertTrue(requested.toString().contains("q=climate+change"))
        assertTrue(requested.toString().contains("rows=5"))
        assertTrue(requested.toString().contains("start=0"))
    }

    @Test
    fun rejectsInvalidQueriesAndMalformedPayloads() {
        val client = EuDataClient()
        assertTrue(runCatching { runBlocking { client.search("x") } }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { runBlocking { client.search("climate", 41) } }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { runBlocking { client.parseResponse("""{"success":false}""") } }.exceptionOrNull() != null)
    }

    @Test
    fun rejectsHttpErrors() = runBlocking {
        val unavailable = EuDataClient(
            transport = EuDataHttpTransport { _, _, _ -> EuDataHttpResponse(503, "unavailable") }
        )
        assertTrue(runCatching { unavailable.search("climate") }.exceptionOrNull()?.message.orEmpty().contains("HTTP 503"))
    }
}
