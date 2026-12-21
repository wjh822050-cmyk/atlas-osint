package com.atlasosint.app

import android.content.Context
import android.text.Html
import android.util.Xml
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.IOException
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

/**
 * Background RSS refresh. WorkManager runs this only when a network is available.
 * The same local rule classifier is used as the foreground app.
 */
class NewsRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = NewsArchiveDbHelper(applicationContext)
        try {
            val articles = fetchFeed()
            val knownLinks = db.getKnownArticleLinks(articles.map { it.link })
            val knownCategories = db.getCategoryCounts().keys
            val newArticles = articles.filterNot { it.link in knownLinks }
            val classified = newArticles.map { article ->
                ArchivedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    categories = NewsClassifier.classifyArticle(
                        article.title, article.summary, knownCategories, article.content
                    ),
                    classificationVersion = CLASSIFICATION_VERSION,
                    content = article.content,
                    publisher = article.publisher
                )
            }
            if (classified.isNotEmpty()) db.saveArticles(classified)

            // Keep existing saved reports on the current deterministic rules as well.
            while (true) {
                val batch = db.getArticlesForReclassification(50, CLASSIFICATION_VERSION)
                if (batch.isEmpty()) break
                val categories = db.getCategoryCounts().keys
                db.saveArticles(batch.map { article ->
                    article.copy(
                        categories = NewsClassifier.classifyArticle(
                            article.title, article.summary, categories, article.content
                        ),
                        classificationVersion = CLASSIFICATION_VERSION
                    )
                })
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } finally {
            db.close()
        }
    }

    private suspend fun fetchFeed(): List<FeedArticle> {
        val combined = mutableListOf<FeedArticle>()
        var failedFeeds = 0
        NewsRssFeeds.all.forEach { feed ->
            try {
                combined += fetchSingleFeed(feed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failedFeeds++
            }
        }
        // Generate per-section RSS-equivalent entries from the Chinese site's live listing pages.
        ChosunChineseSectionFeeds.all.forEach { source ->
            try {
                combined += fetchChosunSection(source)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failedFeeds++
            }
        }

        // Fetch the uncovered CCTV and Xinhua section pages concurrently, with a
        // small bound so a full refresh does not create dozens of simultaneous requests.
        val sectionResults = coroutineScope {
            val semaphore = Semaphore(6)
            GeneratedNewsSectionFeeds.all.map { source ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        try {
                            fetchGeneratedSection(source) to false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList<FeedArticle>() to true
                        }
                    }
                }
            }.awaitAll()
        }
        failedFeeds += sectionResults.count { it.second }
        sectionResults.forEach { (articles, _) -> combined += articles }
        val uniqueArticles = combined.distinctBy { it.link }
        if (uniqueArticles.isEmpty()) {
            throw IOException(
                "All configured news sources failed: $failedFeeds/" +
                    (NewsRssFeeds.all.size + ChosunChineseSectionFeeds.all.size + GeneratedNewsSectionFeeds.all.size)
            )
        }
        return uniqueArticles
    }


    private fun fetchChosunSection(source: ChosunSectionSource): List<FeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("朝鲜日报中文网 ${source.sectionName} 页面 HTTP $code")
            }
            val articles = connection.inputStream.use { input ->
                ChosunChineseSectionFeeds.parse(input, source.listingUrl, source.sectionName)
            }.map { article ->
                FeedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    content = article.summary,
                    publisher = article.publisher
                )
            }
            if (articles.isEmpty()) {
                throw IOException("朝鲜日报中文网 ${source.sectionName} 栏目没有有效文章")
            }
            return articles
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchGeneratedSection(source: GeneratedNewsSectionSource): List<FeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${source.publisher} 栏目页面 HTTP $code")
            val articles = connection.inputStream.use { input ->
                GeneratedNewsSectionFeeds.parse(input, source.listingUrl, source)
            }.map { article ->
                FeedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    content = article.summary,
                    publisher = article.publisher
                )
            }
            if (articles.isEmpty()) throw IOException("${source.publisher} 页面没有解析到有效文章")
            return articles
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchSingleFeed(feed: NewsRssFeed): List<FeedArticle> {
        val connection = (URL(feed.url).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.19.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("${feed.sourceName} RSS HTTP $code")
            return connection.inputStream.use { parseFeed(it, feed) }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFeed(input: java.io.InputStream, feed: NewsRssFeed): List<FeedArticle> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, null)
        }
        val articles = mutableListOf<FeedArticle>()
        var insideEntry = false
        var title = ""
        var link = ""
        var publishedAt = ""
        var summary = ""
        var content = ""
        var sourceUrl = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (tag == "item" || tag == "entry") {
                        insideEntry = true
                        title = ""; link = ""; publishedAt = ""; summary = ""; content = ""; sourceUrl = ""
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "source" -> {
                                sourceUrl = parser.getAttributeValue(null, "url").orEmpty()
                                parser.nextText()
                            }
                            "link" -> link = parser.getAttributeValue(null, "href")
                                ?: parser.nextText().trim()
                            "pubdate", "published", "updated" -> publishedAt = parser.nextText().trim()
                            "description", "summary", "content", "encoded" -> {
                                val raw = parser.nextText().trim()
                                if (raw.isNotBlank()) {
                                    val body = cleanBody(raw)
                                    if (body.length > content.length) content = body
                                    if (body.length > summary.length) summary = body
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (insideEntry && (tag == "item" || tag == "entry")) {
                        val canonicalLink = feed.canonicalizeArticleLink(link)
                        if (title.isNotBlank() && feed.acceptsArticleLink(canonicalLink, sourceUrl)) {
                            articles += FeedArticle(
                                title = title,
                                link = canonicalLink,
                                publishedAt = NewsPublicationTime.normalize(publishedAt),
                                summary = summary.take(MAX_SUMMARY_LENGTH),
                                content = content.take(MAX_CONTENT_LENGTH),
                                publisher = feed.sourceName
                            )
                        }
                        insideEntry = false
                    }
                }
            }
        }
        if (articles.isEmpty()) throw IOException("RSS 中没有解析到有效新闻条目")
        return articles
    }

    private fun cleanBody(raw: String): String =
        Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace(Regex("\\s+"), " ").trim().take(MAX_CONTENT_LENGTH)

    private data class FeedArticle(
        val title: String,
        val link: String,
        val publishedAt: String,
        val summary: String,
        val content: String,
        val publisher: String
    )

    companion object {
        private const val CLASSIFICATION_VERSION = 11
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_CONTENT_LENGTH = 100_000
        private const val MAX_RETRIES = 5
    }
}
