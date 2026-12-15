package com.atlasosint.app

import android.content.Context
import java.io.ByteArrayInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewsArchiveRatingIntegrationTest {
    private lateinit var context: Context
    private lateinit var database: NewsArchiveDbHelper

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("atlas_news_archive.db")
        database = NewsArchiveDbHelper(context)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase("atlas_news_archive.db")
    }

    @Test
    fun parsedRssArticleSurvivesCompressionCategoryReadAndLocalImpactRating() {
        val link = "https://example.com/articles/cross-border-energy-outage"
        val body = "多个国家出现持续能源供应中断，工业和居民生活受到严重影响。"
        val xml = """<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
            <channel><item>
            <title>多个国家能源供应中断已发生</title>
            <link>$link</link>
            <description><![CDATA[多个国家能源供应出现持续中断。]]></description>
            <content:encoded><![CDATA[$body]]></content:encoded>
            </item></channel></rss>"""
        val feed = NewsRssFeed("https://feeds.example.com/news.xml", "示例新闻源", "example.com")
        val parsed = NewsRssArticleParser.parse(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), feed
        ).single()

        database.saveArticles(listOf(ArchivedArticle(
            title = parsed.title,
            link = parsed.link,
            publishedAt = "2026-12-15T08:00:00Z",
            summary = parsed.summary,
            categories = listOf("经济与金融", "国际关系"),
            classificationVersion = 11,
            content = parsed.content,
            publisher = parsed.publisher,
            contentCoverage = parsed.contentCoverage
        )))

        val restored = database.getArticlesByCategory("经济与金融", limit = 10, offset = 0).single()
        assertEquals(body, restored.content)
        assertEquals(ArticleContentCoverage.RSS_SYNDICATED, restored.contentCoverage)
        assertEquals(body, database.getArticleContent(link))
        assertEquals(2, database.getCategoryCounts().size)

        val rating = ImpactRatingEngine.rate(ImpactArticle(
            title = restored.title, summary = restored.summary, content = restored.content
        ))
        assertEquals(ImpactRatingStatus.RATED, rating.ratingStatus)
        assertEquals(4, rating.level)
    }
}
