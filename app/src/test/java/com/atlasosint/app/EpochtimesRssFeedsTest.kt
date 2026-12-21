package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpochtimesRssFeedsTest {
    @Test
    fun registersEveryVerifiedNonEmptyEpochTimesSimplifiedChineseFeed() {
        val expectedIds = setOf(
            "nsc413", "nsc412", "nsc418", "ncid1349362", "ncid1184623",
            "nsc414", "nccomment", "nf1191090", "instant-news", "nsc419",
            "nsc420", "ncyule", "nsc2007", "nsc2008", "ncChineseCommunity",
            "ncid277", "ncid278", "ncid279", "ncid280", "ncid281", "ncid282",
            "ncid283", "ncid2420",
            "ncid1078158", "ncid1078159", "ncid1078160", "ncid1078161",
            "ncid1078162", "ncid1078163",
            "ncid1184667", "ncid1184669", "ncid1184670", "ncid1184671",
            "ncid1184675", "ncid1184676"
        )
        val feeds = EpochtimesRssFeeds.all

        assertEquals(35, feeds.size)
        assertEquals(expectedIds, feeds.map {
            it.url.removePrefix("https://www.epochtimes.com/gb/xml/").removeSuffix(".rss")
        }.toSet())
        assertEquals(35, feeds.map { it.url }.toSet().size)
        assertTrue(feeds.all {
            it.sourceName == "大纪元时报" &&
                it.url.startsWith("https://www.epochtimes.com/gb/xml/") &&
                it.url.endsWith(".rss")
        })
    }

    @Test
    fun everyFeedAcceptsOnlySimplifiedChineseOriginalArticleLinks() {
        val feed = EpochtimesRssFeeds.all.first()
        assertTrue(feed.acceptsArticleLink(
            "https://www.epochtimes.com/gb/26/12/21/n14911246.htm"
        ))
        assertTrue(feed.acceptsArticleLink(
            "https://sf.epochtimes.com/gb/example/article.htm"
        ))
        assertFalse(feed.acceptsArticleLink(
            "https://www.epochtimes.com/b5/26/12/21/n14911246.htm"
        ))
        assertFalse(feed.acceptsArticleLink(
            "https://www.epochtimes.com.evil.example/gb/26/12/21/article.htm"
        ))
        assertFalse(feed.acceptsArticleLink(
            "http://www.epochtimes.com/gb/26/12/21/article.htm"
        ))
    }
}
