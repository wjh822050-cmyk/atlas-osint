package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    }

    @Test
    fun refreshGateAllowsOnlyOneRefreshAtATime() {
        NewsRefreshGate.release()
        assertTrue(NewsRefreshGate.tryAcquire())
        assertFalse(NewsRefreshGate.tryAcquire())
        NewsRefreshGate.release()
        assertTrue(NewsRefreshGate.tryAcquire())
        NewsRefreshGate.release()
    }
}
