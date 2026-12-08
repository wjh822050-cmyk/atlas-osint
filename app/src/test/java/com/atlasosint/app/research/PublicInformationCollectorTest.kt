package com.atlasosint.app.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicInformationCollectorTest {
    private fun task(
        geography: String = "全球",
        workstreams: List<CollectionWorkstream>
    ) = ResearchTask(
        id = "collector-test",
        taskNumber = "ATLAS-COLLECTOR-TEST",
        title = "采集测试",
        originalQuestion = "测试研究问题",
        researchObject = "乌克兰",
        topics = "外交政策",
        timeRange = "最近30天",
        geographicScope = geography,
        coreQuestions = listOf("事件经过是什么？"),
        researchFocus = "",
        status = ResearchTaskStatus.NOT_STARTED,
        createdAt = 1L,
        updatedAt = 1L,
        investigationQuestions = workstreams.flatMap { it.relatedQuestions },
        informationCollectionPlan = InformationCollectionPlan(
            workstreams = workstreams,
            generalRules = emptyList(),
            excludedSources = emptyList()
        )
    )

    @Test
    fun rssParserKeepsOriginalLinkPublisherDateAuthorAndSourcePayload() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"
                 xmlns:dc="http://purl.org/dc/elements/1.1/">
              <channel>
                <item>
                  <title>Ukraine public update</title>
                  <link>https://example.org/article-1</link>
                  <pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate>
                  <dc:creator>Reporter A</dc:creator>
                  <description>Original feed summary about Ukraine.</description>
                  <source>Example Publisher</source>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val entry = PublicInformationCollector.parseRssForTesting(xml).single()

        assertEquals("Ukraine public update", entry.title)
        assertEquals("https://example.org/article-1", entry.url)
        assertEquals("Tue, 08 Dec 2026 10:00:00 GMT", entry.publishedAt)
        assertEquals("Reporter A", entry.author)
        assertEquals("Example Publisher", entry.publisher)
        assertTrue(entry.content.contains("Original feed summary"))
        assertTrue(entry.payload.contains("article-1"))
        assertNull(entry.eventTime)
    }

    @Test
    fun rssParserOnlySetsEventTimeWhenTheFeedExplicitlyProvidesOne() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <title>Test event record</title>
                <link href="https://example.org/atom-item"/>
                <published>2026-12-08T10:00:00Z</published>
                <eventDate>2026-12-07</eventDate>
                <author><name>Author B</name></author>
                <summary>Atom summary.</summary>
              </entry>
            </feed>
        """.trimIndent()

        val entry = PublicInformationCollector.parseRssForTesting(xml).single()

        assertEquals("https://example.org/atom-item", entry.url)
        assertEquals("2026-12-08T10:00:00Z", entry.publishedAt)
        assertEquals("2026-12-07", entry.eventTime)
        assertEquals("Author B", entry.author)
    }

    @Test
    fun independentChannelsAreSelectedFromSavedWorkstreamInstructions() {
        val streams = listOf(
            CollectionWorkstream("事件经过与时间线", listOf("发生了什么？"), "优先渠道：新闻媒体及通讯社；国际组织公开资料；学术论文和研究机构。"),
            CollectionWorkstream("各方公开立场", listOf("公开声明有哪些？"), "优先渠道：国际组织公开资料。")
        )

        val selected = PublicInformationCollector.selectedSourceIdsForTesting(task(workstreams = streams))

        assertTrue(selected.contains("euronews_world"))
        assertTrue(selected.contains("dw_english"))
        assertTrue(selected.contains("un_news"))
        assertTrue(selected.contains("crossref"))
        assertFalse(selected.contains("federal_register"))
    }

    @Test
    fun federalRegisterAdapterIsOnlyEnabledForUnitedStatesResearch() {
        val stream = CollectionWorkstream(
            "官方资料",
            listOf("美国政府发布了什么文件？"),
            "优先渠道：美国政府公开资料、法律法规和监管文件。"
        )

        val unitedStates = PublicInformationCollector.selectedSourceIdsForTesting(
            task(geography = "美国", workstreams = listOf(stream))
        )
        val global = PublicInformationCollector.selectedSourceIdsForTesting(
            task(geography = "全球", workstreams = listOf(stream))
        )

        assertTrue(unitedStates.contains("federal_register"))
        assertFalse(global.contains("federal_register"))
    }

    @Test
    fun chineseResearchTermsExpandToEnglishSearchTermsForInternationalProviders() {
        val workstream = CollectionWorkstream(
            "学术研究",
            listOf("有哪些研究证据？"),
            "优先渠道：学术论文和研究机构。"
        )
        val query = PublicInformationCollector.buildQueryForTesting(
            task(workstreams = listOf(workstream))
        )

        assertTrue(query.contains("Ukraine"))
        assertTrue(query.contains("foreign policy"))
    }

}
