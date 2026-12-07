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
class UkDataClientTest {
    private val fixture = """
        {
          "help": "https://ckan.publishing.service.gov.uk/api/3/action/help_show?name=package_search",
          "success": true,
          "result": {
            "count": 2,
            "results": [
              {
                "id": "dataset-id-1",
                "name": "uk-climate-observations",
                "title": "UK Climate Observations",
                "metadata_modified": "2026-11-20T09:00:00Z",
                "notes": "Public climate observations",
                "organization": {"title": "Met Office"}
              },
              {
                "id": "dataset-id-2",
                "name": "uk-water-quality",
                "title": "UK Water Quality",
                "metadata_modified": "2026-10-15T10:00:00Z",
                "notes": "Public water measurements",
                "organization": {"title": "Environment Agency"}
              },
              {
                "id": "duplicate",
                "name": "uk-climate-observations",
                "title": "Duplicate"
              },
              {
                "id": "bad",
                "name": "../bad-slug",
                "title": "Invalid URL"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesCkanResultsAndDeduplicatesDatasetUrls() {
        val results = UkDataClient().parseResponse(fixture)
        assertEquals(2, results.size)
        assertEquals("UK Climate Observations", results.first().title)
        assertEquals("Met Office", results.first().publisher)
        assertEquals("2026-11-20T09:00:00Z", results.first().modifiedAt)
        assertEquals("Public climate observations", results.first().excerpt)
        assertEquals("https://www.data.gov.uk/dataset/uk-climate-observations", results.first().url)
        assertEquals("data.gov.uk", results.first().sourceName)
        assertEquals(64, results.first().contentHash.length)
    }

    @Test
    fun postsJsonToOfficialCkanApiAndBoundsResults() = runBlocking {
        var requested: URL? = null
        var requestBody: String? = null
        val client = UkDataClient(
            transport = UkDataHttpTransport { url, body, connect, read ->
                requested = url
                requestBody = body
                assertEquals(8_000, connect)
                assertEquals(8_000, read)
                UkDataHttpResponse(200, fixture)
            }
        )
        val results = client.search("  climate change  ", limit = 1)
        assertEquals(1, results.size)
        assertEquals("https://ckan.publishing.service.gov.uk/api/3/action/package_search", requested.toString())
        assertTrue(requestBody.orEmpty().contains("\"q\":\"climate change\""))
        assertTrue(requestBody.orEmpty().contains("\"rows\":1"))
    }

    @Test
    fun rejectsInvalidQueryAndLimit() {
        val client = UkDataClient()
        assertTrue(runCatching { runBlocking { client.search("x") } }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { runBlocking { client.search("climate", 21) } }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun rejectsHttpErrorsAndMalformedCkanPayloads() = runBlocking {
        val unavailable = UkDataClient(
            transport = UkDataHttpTransport { _, _, _, _ -> UkDataHttpResponse(503, "unavailable") }
        )
        assertTrue(runCatching { unavailable.search("climate") }.exceptionOrNull()?.message.orEmpty().contains("HTTP 503"))
        assertTrue(runCatching { UkDataClient().parseResponse("""{"items":[]}""") }.exceptionOrNull() != null)
    }
}
