package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.InputStream
import java.net.URI

/**
 * A generated RSS input backed by a Chosun Chinese section listing page.
 * The publisher does not expose a documented RSS URL for these sections;
 * each HTML listing is parsed into the same article model as a normal RSS feed.
 */
internal data class ChosunSectionSource(
    val sectionName: String,
    val listingUrl: String
)

internal data class ChosunSectionArticle(
    val title: String,
    val link: String,
    val publishedAt: String,
    val summary: String,
    val publisher: String
)

internal object ChosunChineseSectionFeeds {
    private const val BASE = "https://cnnews.chosun.com/client/news/"

    val all: List<ChosunSectionSource> = listOf(
        ChosunSectionSource("韩半岛", BASE + "lst.asp?cate=C01&mcate=M1001"),
        ChosunSectionSource("两岸三地", BASE + "lst.asp?cate=C01&mcate=M1002"),
        ChosunSectionSource("国际", BASE + "lst.asp?cate=C01&mcate=M1003"),
        ChosunSectionSource("经济", BASE + "lst.asp?cate=C01&mcate=M1004"),
        ChosunSectionSource("评论", BASE + "lst.asp?cate=C08"),
        ChosunSectionSource("韩流广场", BASE + "lst.asp"),
        ChosunSectionSource("全部文章", BASE + "all_lst.asp")
    )

    fun parse(html: String, pageUrl: String, sectionName: String): List<ChosunSectionArticle> {
        return parse(Jsoup.parse(html, pageUrl), pageUrl, sectionName)
    }

    fun parse(input: InputStream, pageUrl: String, sectionName: String): List<ChosunSectionArticle> =
        parse(Jsoup.parse(input, null, pageUrl), pageUrl, sectionName)

    private fun parse(document: Document, pageUrl: String, sectionName: String): List<ChosunSectionArticle> {
        return document.select("a[href*=/client/news/viw.asp]")
            .mapNotNull { anchor ->
                val link = anchor.absUrl("href")
                if (!isOriginalArticleUrl(link)) return@mapNotNull null

                val title = anchor.selectFirst("strong")?.text()?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null

                val summary = anchor.selectFirst("em")?.text()?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: anchor.selectFirst("p")?.text()?.trim().orEmpty()
                val date = DATE.find(anchor.text())?.value.orEmpty()

                ChosunSectionArticle(
                    title = title,
                    link = link,
                    publishedAt = NewsPublicationTime.normalize(date),
                    summary = summary.take(400),
                    publisher = "朝鲜日报中文网·$sectionName"
                )
            }
            .distinctBy { it.link }
    }

    private fun isOriginalArticleUrl(link: String): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return false }
        if (uri.scheme != "https" || !uri.host.equals("cnnews.chosun.com", ignoreCase = true)) {
            return false
        }
        if (uri.path != "/client/news/viw.asp") return false
        return Regex("(?:^|&)nNewsNumb=\\d+(?:&|$)")
            .containsMatchIn(uri.rawQuery.orEmpty())
    }

    private val DATE = Regex("20\\d{2}-\\d{2}-\\d{2}")
}
