package com.atlasosint.app

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticlePageFetcherTest {
    private val validLink = "https://www.bbc.com/zhongwen/articles/example"

    @Test
    fun onlyRegisteredHttpsArticleUrlsAreAllowed() {
        assertTrue(ArticlePageFetcher.isAllowedArticleUrl(validLink))
        assertTrue(ArticlePageFetcher.isAllowedArticleUrl("https://www.voachinese.com/a/example/123.html"))
        assertTrue(ArticlePageFetcher.isAllowedArticleUrl("https://news.cctv.com/news/example.shtml"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://www.voachinese.com/"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://www.voachinese.com/section/news"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://news.cctv.com/"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://news.cctv.com/china/"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("http://www.bbc.com/zhongwen/articles/example"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://evil.example/article"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://www.bbc.com:8443/zhongwen/articles/example"))
        assertFalse(ArticlePageFetcher.isAllowedArticleUrl("https://user@www.bbc.com/zhongwen/articles/example"))
    }

    @Test
    fun extractsReadableArticleBodyAndRemovesNavigation() {
        val paragraph = "这是一段新闻正文，说明事件背景、发展过程和实际影响。".repeat(8)
        val html = """
            <html><body>
              <nav>首页 国际 国内 登录</nav>
              <article><h1>报道标题</h1><p>$paragraph</p><p>$paragraph</p></article>
              <footer>版权声明 联系我们</footer>
            </body></html>
        """.trimIndent()
        val text = ArticlePageFetcher().extractArticleText(html, validLink)
        assertNotNull(text)
        assertTrue(text!!.contains("事件背景"))
        assertFalse(text.contains("首页 国际 国内"))
    }

    @Test
    fun rejectsEmptyOrLowQualityHtml() {
        assertNull(ArticlePageFetcher().extractArticleText("<html><body><nav>新闻</nav></body></html>", validLink))
        assertNull(ArticlePageFetcher().extractArticleText("<html><body><p>只有一句。</p></body></html>", validLink))
    }

    @Test
    fun rejectsRedirectToNonWhitelistedHostBeforeOpeningIt() {
        var opened = 0
        val fetcher = ArticlePageFetcher { url ->
            opened++
            FakeConnection(url, 302, location = "https://evil.example/steal")
        }
        assertEquals(ArticlePageFetchStatus.INVALID, fetcher.fetchDetailed(validLink).status)
        assertEquals(1, opened)
    }

    @Test
    fun followsOnlyValidatedHttpsRedirects() {
        var opened = 0
        val body = """
            <html><body><article>
            新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。新闻正文说明事件经过和影响。
            </article></body></html>
        """.trimIndent().toByteArray()
        val fetcher = ArticlePageFetcher { url ->
            opened++
            if (opened == 1) FakeConnection(url, 302, location = "https://www.bbc.com/zhongwen/articles/final")
            else FakeConnection(url, 200, body = body)
        }
        val result = fetcher.fetchDetailed(validLink)
        assertEquals(ArticlePageFetchStatus.AVAILABLE, result.status)
        assertNotNull(result.content)
        assertEquals(2, opened)
    }

    @Test
    fun rejectsOversizedResponsesAndNonHtmlContent() {
        val oversized = ByteArray(1_048_577) { 'x'.code.toByte() }
        val oversizedFetcher = ArticlePageFetcher { url ->
            FakeConnection(url, 200, body = oversized, contentTypeValue = "text/html")
        }
        assertNull(oversizedFetcher.fetch(validLink))

        val nonHtmlFetcher = ArticlePageFetcher { url ->
            FakeConnection(url, 200, body = ByteArray(0), contentTypeValue = "application/pdf")
        }
        assertNull(nonHtmlFetcher.fetch(validLink))
    }

    @Test
    fun rejectsHttpErrorResponsesAndConnectionTimeouts() {
        val notFoundFetcher = ArticlePageFetcher { url ->
            FakeConnection(url, 404)
        }
        assertNull(notFoundFetcher.fetch(validLink))
        assertEquals(ArticlePageFetchStatus.GONE, notFoundFetcher.fetchDetailed(validLink).status)

        val timeoutFetcher = ArticlePageFetcher { url ->
            object : HttpURLConnection(url) {
                override fun connect() {}
                override fun disconnect() {}
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int = throw java.net.SocketTimeoutException("timeout")
            }
        }
        assertNull(timeoutFetcher.fetch(validLink))
        assertEquals(ArticlePageFetchStatus.TEMPORARY_FAILURE, timeoutFetcher.fetchDetailed(validLink).status)
    }

    private class FakeConnection(
        url: URL,
        private val status: Int,
        private val body: ByteArray = ByteArray(0),
        private val contentTypeValue: String = "text/html; charset=utf-8",
        private val location: String? = null
    ) : HttpURLConnection(url) {
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = status
        override fun getInputStream() = ByteArrayInputStream(body)
        override fun getContentType(): String = contentTypeValue
        override fun getContentLengthLong(): Long = body.size.toLong()
        override fun getHeaderField(name: String): String? =
            if (name.equals("Location", ignoreCase = true)) location else null
    }
}
