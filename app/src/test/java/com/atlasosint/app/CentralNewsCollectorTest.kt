package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CentralNewsCollectorTest {
    @Test
    fun registersEveryOfficialRssCategoryIncludingEntertainment() {
        assertEquals(11, CentralNewsCollector.sources.size)
        assertEquals(11, CentralNewsCollector.sources.map { it.second }.distinct().size)
        assertTrue(CentralNewsCollector.sources.any { it.second == "https://feeds.feedburner.com/rsscna/stars" })
        assertTrue(CentralNewsCollector.sources.all { it.second.startsWith("https://feeds.feedburner.com/rsscna/") })
    }

    @Test
    fun includesTheOfficialSiteWideAtomIndex() {
        assertEquals(12, CentralNewsCollector.allSources.size)
        assertTrue(CentralNewsCollector.allSources.any { it.second == CentralNewsCollector.atomFeed })
    }
}
