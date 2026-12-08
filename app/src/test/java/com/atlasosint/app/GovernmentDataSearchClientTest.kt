package com.atlasosint.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GovernmentDataSearchClientTest {
    private val dataGovFixture = """
        {"results":[
          {"title":"Climate ocean observations","description":"Measurements of ocean temperature and climate trends.","identifier":"us-1","slug":"climate-ocean-observations","publisher":"NOAA","keyword":["climate","ocean"],"last_harvested_date":"2026-11-30T00:00:00Z","dcat":{"accessLevel":"public"}},
          {"title":"Climate observations only","description":"Temperature readings without marine coverage.","identifier":"us-2","slug":"climate-only","publisher":"Agency","keyword":["climate"]},
          {"title":"Climate ocean restricted dataset","description":"Ocean climate records restricted to authorized users.","identifier":"us-3","slug":"restricted-climate-ocean","publisher":"Agency","keyword":["climate","ocean"],"dcat":{"accessLevel":"restricted public"}}
        ]}
    """.trimIndent()

    private val euFixture = """
        {"results":[
          {"id":"eu-climate-ocean","title":"Climate ocean observations","description":"European ocean temperature and climate trends.","publisher":{"name":"European Environment Agency"},"modified":"2026-11-30T00:00:00Z","url":"https://data.europa.eu/data/datasets/eu-climate-ocean"}
        ]}
    """.trimIndent()

    private val ukFixture = """
        {"success":true,"result":{"results":[
          {"title":"Climate ocean observations","name":"climate-ocean-observations","notes":"Ocean temperature and climate trends.","metadata_modified":"2026-11-30T00:00:00Z","organization":{"title":"Met Office"}}
        ]}}
    """.trimIndent()

    @Test
    fun parsesUsCatalogAndAppliesAllKeywordTerms() {
        val results = GovernmentDataSearchClient().parseResponse(
            GovernmentDataProvider.US, dataGovFixture, "climate ocean"
        )
        assertEquals(1, results.size)
        assertEquals("美国政府开放数据", results.single().sourceName)
        assertEquals("NOAA", results.single().publisher)
        assertEquals("https://catalog.data.gov/dataset/climate-ocean-observations", results.single().url)
        assertEquals(UnifiedSearchSourceType.GOVERNMENT_DATA, results.single().sourceType)
    }

    @Test
    fun parsesEuropeanCatalogAndKeepsOfficialDatasetUrl() {
        val results = GovernmentDataSearchClient().parseResponse(
            GovernmentDataProvider.EU, euFixture, "climate ocean"
        )
        assertEquals(1, results.size)
        assertEquals("欧盟政府开放数据", results.single().sourceName)
        assertEquals("European Environment Agency", results.single().publisher)
        assertEquals("https://data.europa.eu/data/datasets/eu-climate-ocean", results.single().url)
    }

    @Test
    fun parsesUkCkanCatalogAndBuildsOfficialDatasetPage() {
        val results = GovernmentDataSearchClient().parseResponse(
            GovernmentDataProvider.UK, ukFixture, "climate ocean"
        )
        assertEquals(1, results.size)
        assertEquals("英国政府开放数据", results.single().sourceName)
        assertEquals("Met Office", results.single().publisher)
        assertEquals("https://www.data.gov.uk/dataset/climate-ocean-observations", results.single().url)
    }

    @Test
    fun excludesDatasetsWithExplicitlyRestrictedAccess() {
        val fixture = """{"results":[{"title":"Climate ocean restricted dataset","description":"Climate ocean records","identifier":"restricted-1","slug":"restricted","dcat":{"accessLevel":"restricted public"}}]}"""
        assertTrue(
            GovernmentDataSearchClient().parseResponse(
                GovernmentDataProvider.US, fixture, "climate ocean"
            ).isEmpty()
        )
    }

    @Test
    fun emptyCatalogResponsesProduceNoPlaceholderResults() {
        val client = GovernmentDataSearchClient()
        assertTrue(client.parseResponse(GovernmentDataProvider.US, """{"results":[]}""", "climate").isEmpty())
        assertTrue(client.parseResponse(GovernmentDataProvider.EU, """{"results":[]}""", "climate").isEmpty())
        assertTrue(client.parseResponse(GovernmentDataProvider.UK, """{"success":true,"result":{"results":[]}}""", "climate").isEmpty())
    }

    @Test
    fun sendsProviderSpecificOfficialRequestsAndHandlesHttpErrors() = runBlocking {
        val requests = mutableListOf<String>()
        val client = GovernmentDataSearchClient(
            transport = GovernmentDataHttpTransport { url, method, body, headers, _, _ ->
                requests += url.host + "|" + method + "|" + body.orEmpty() + "|" + headers["X-Api-Key"].orEmpty()
                val fixture = when (url.host) {
                    "api.gsa.gov" -> dataGovFixture
                    "data.europa.eu" -> euFixture
                    "www.data.gov.uk" -> ukFixture
                    else -> ukFixture
                }
                GovernmentDataHttpResponse(200, fixture)
            }
        )
        assertEquals(1, client.search("climate ocean", GovernmentDataProvider.US).size)
        assertEquals(1, client.search("climate ocean", GovernmentDataProvider.EU).size)
        assertEquals(1, client.search("climate ocean", GovernmentDataProvider.UK).size)
        assertTrue(requests[0].startsWith("api.gsa.gov|GET|"))
        assertTrue(requests[0].endsWith("|DEMO_KEY"))
        assertTrue(requests[1].startsWith("data.europa.eu|POST|"))
        assertTrue(requests[1].contains("\"filters\":[\"dataset\"]"))
        assertTrue(requests[2].startsWith("www.data.gov.uk|POST|"))
        assertTrue(requests[2].contains("\"rows\":30"))

        val unavailable = GovernmentDataSearchClient(
            transport = GovernmentDataHttpTransport { _, _, _, _, _, _ ->
                GovernmentDataHttpResponse(503, "unavailable")
            }
        )
        val error = runCatching { unavailable.search("climate", GovernmentDataProvider.US) }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("HTTP 503"))
    }

    @Test
    fun rejectsMalformedResponsesAndSkipsBlankDatasetTitles() {
        val client = GovernmentDataSearchClient()
        val malformed = runCatching {
            client.parseResponse(GovernmentDataProvider.US, """{"unexpected":[]}""", "climate")
        }.exceptionOrNull()
        assertTrue(malformed != null)
        val noTitle = """{"results":[{"title":" ","slug":"empty"},{"title":"Climate report","slug":"climate-report"}]}"""
        assertEquals(1, client.parseResponse(GovernmentDataProvider.US, noTitle, "climate").size)
    }
}
