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
class DataGovClientTest {
    private val fixture = """
        {
          "success": true,
          "result": {
            "count": 4,
            "results": [
              {
                "name": "climate-observations",
                "title": "Climate Observations",
                "metadata_modified": "2026-11-01T00:00:00",
                "notes": "Public climate observations",
                "organization": {"title": "NOAA"}
              },
              {
                "name": "water-quality",
                "title": "Water Quality",
                "metadata_modified": "2026-10-15T00:00:00",
                "notes": "Public water measurements",
                "organization": {"title": "EPA"}
              },
              {
                "name": "climate-observations",
                "title": "Duplicate",
                "organization": {"title": "NOAA"}
              },
              {
                "name": "../invalid-slug",
                "title": "Invalid URL record"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesCurrentCatalogueMetadataAndDeduplicatesDatasetUrls() {
        val results = DataGovClient().parseResponse(fixture)

        assertEquals(2, results.size)
        assertEquals("Climate Observations", results.first().title)
        assertEquals("NOAA", results.first().publisher)
        assertEquals("2026-11-01T00:00:00", results.first().modifiedAt)
        assertEquals("Public climate observations", results.first().excerpt)
        assertEquals("https://catalog.data.gov/dataset/climate-observations", results.first().url)
        assertEquals(64, results.first().contentHash.length)
    }

    @Test
    fun requestsOnlyTheOfficialPublicCatalogueAndBoundsResults() = runBlocking {
        var requested: URL? = null
        val client = DataGovClient(
            transport = DataGovHttpTransport { url, connect, read ->
                requested = url
                assertEquals(8_000, connect)
                assertEquals(8_000, read)
                DataGovHttpResponse(200, fixture)
            }
        )

        val results = client.search("  climate change  ", limit = 1)
        assertEquals(1, results.size)
        assertTrue(requested.toString().startsWith("https://catalog.data.gov/api/3/action/package_search?"))
        assertTrue(requested.toString().contains("q=climate+change"))
        assertTrue(requested.toString().contains("rows=1"))
    }

    @Test
    fun rejectsInvalidQueryAndLimit() {
        val client = DataGovClient()
        assertTrue(runCatching { runBlocking { client.search("x") } }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { runBlocking { client.search("climate", 41) } }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun rejectsHttpErrorsAndMalformedCataloguePayloads() = runBlocking {
        val unavailable = DataGovClient(
            transport = DataGovHttpTransport { _, _, _ -> DataGovHttpResponse(503, "unavailable") }
        )
        assertTrue(runCatching { unavailable.search("climate") }.exceptionOrNull()?.message.orEmpty().contains("HTTP 503"))

        val malformed = DataGovClient()
        assertTrue(runCatching { malformed.parseResponse("""{"items":[]}""") }.exceptionOrNull() != null)
    }
}
