package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsSourceCatalogTest {
    @Test
    fun catalogIncludesEveryConfiguredSourceFamilyExactlyOnce() {
        val sources = NewsSourceCatalog.all
        assertEquals(NewsRssFeeds.all.size, sources.filterIsInstance<NewsSource.Rss>().size)
        assertEquals(ChosunChineseSectionFeeds.all.size, sources.filterIsInstance<NewsSource.ChosunSection>().size)
        assertEquals(GeneratedNewsSectionFeeds.all.size, sources.filterIsInstance<NewsSource.GeneratedSection>().size)
        assertEquals(
            NewsRssFeeds.all.size + ChosunChineseSectionFeeds.all.size + GeneratedNewsSectionFeeds.all.size,
            sources.size
        )
        assertTrue(sources.map { it.id }.distinct().size == sources.size)
    }

    @Test
    fun refreshGateAllowsOnlyOneRefreshAtATime() {
        val firstToken = NewsRefreshGate.tryAcquire()
        assertNotNull(firstToken)
        assertNull(NewsRefreshGate.tryAcquire())
        assertTrue(NewsRefreshGate.release(firstToken!!))

        val secondToken = NewsRefreshGate.tryAcquire()
        assertNotNull(secondToken)
        assertTrue(NewsRefreshGate.release(secondToken!!))
    }
}
