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
class CrossrefSearchClientTest {
    private val fixture = """
        {
          "message": {
            "items": [
              {
                "DOI": "10.1234/example.1",
                "title": ["Global climate research findings"],
                "published": {"date-parts": [[2025, 6, 2]]},
                "abstract": "<jats:p>Research on climate systems.</jats:p>",
                "publisher": "Example Academic Press"
              },
              {
                "DOI": "10.1234/example.1",
                "title": ["Duplicate record"],
                "published": {"date-parts": [[2025, 6, 2]]}
              },
              {
                "DOI": "javascript:alert(1)",
                "title": ["Unsafe DOI"]
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesWorksNormalizesMetadataAndRejectsUnsafeOrDuplicateDois() {
        val works = CrossrefSearchClient().parse(fixture)

        assertEquals(1, works.size)
        assertEquals("Global climate research findings", works.single().title)
        assertEquals("https://doi.org/10.1234/example.1", works.single().url)
        assertEquals("2025-06-02T00:00:00Z", works.single().publishedAt)
        assertEquals("Research on climate systems.", works.single().excerpt)
        assertEquals("Example Academic Press", works.single().publisher)
        assertEquals(64, works.single().contentHash.length)
        assertEquals(UnifiedSearchSourceType.ACADEMIC, works.single().toUnifiedSearchResult().sourceType)
    }

    @Test
    fun searchUsesCrossrefBibliographicEndpointAndParsesSuccessfulResponse() = runBlocking {
        var requestedUrl = ""
        val client = CrossrefSearchClient(
            transport = CrossrefHttpTransport { url, _, _ ->
                requestedUrl = url.toString()
                CrossrefHttpResponse(200, fixture)
            }
        )

        val works = client.search("climate research")

        assertEquals(1, works.size)
        assertTrue(requestedUrl.startsWith("https://api.crossref.org/works?"))
        assertTrue(requestedUrl.contains("query.bibliographic=climate+research"))
        assertTrue(requestedUrl.contains("rows=30"))
    }

    @Test
    fun rejectsHttpErrorsAndInvalidQueries() = runBlocking {
        val unavailable = CrossrefSearchClient(
            transport = CrossrefHttpTransport { _, _, _ ->
                CrossrefHttpResponse(503, "unavailable")
            }
        )
        val error = runCatching { unavailable.search("climate") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("HTTP 503"))

        val invalid = runCatching { CrossrefSearchClient().search("x") }.exceptionOrNull()
        assertTrue(invalid is IllegalArgumentException)
    }
}
