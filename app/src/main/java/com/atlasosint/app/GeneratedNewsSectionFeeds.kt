package com.atlasosint.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.InputStream
import java.net.URI
import java.util.Locale

/** Official section pages converted locally into RSS-equivalent article streams. */
internal data class GeneratedNewsSectionSource(
    val publisher: String,
    val listingUrl: String,
    val site: GeneratedNewsSite
)

internal data class GeneratedNewsSectionArticle(
    val title: String,
    val link: String,
    val publishedAt: String,
    val summary: String,
    val publisher: String
)

internal enum class GeneratedNewsSite { CCTV, XINHUA }

internal object GeneratedNewsSectionFeeds {
    private const val CCTV = "https://news.cctv.cn/"
    private const val XINHUA = "https://www.news.cn/"

    // Editorial news sections exposed by CCTV's current Chinese news navigation.
    private val cctvSections = listOf(
        "综合新闻" to CCTV,
        "国内" to "${CCTV}china/",
        "国际" to "${CCTV}world/",
        "社会" to "${CCTV}society/",
        "科技" to "${CCTV}tech/",
        "法治" to "${CCTV}law/",
        "文娱" to "${CCTV}ent/",
        "教育" to "${CCTV}edu/",
        "生活" to "${CCTV}life/",
        "财经" to "https://finance.cctv.cn/index.shtml",
        "体育" to "https://sports.cctv.cn/",
        "军事" to "https://military.cctv.cn/index.shtml"
    ).map { (name, url) ->
        GeneratedNewsSectionSource("央视新闻·$name", url, GeneratedNewsSite.CCTV)
    }

    // Current Chinese-language sections linked from Xinhua's official homepage.
    // The old public XML directory is retained only as historical reference: its
    // feeds were found stale, so these live HTML section pages fill the gap.
    private val xinhuaSections = listOf(
        "时政" to "politics/index.html",
        "国际" to "world/index.html",
        "财经" to "fortune/index.htm",
        "评论" to "comments/index.html",
        "港澳" to "gangao/index.html",
        "台湾" to "tw/index.html",
        "教育" to "https://education.news.cn/index.htm",
        "科技" to "tech/index.html",
        "科技前沿" to "sci-tech/index.html",
        "体育" to "sports/",
        "文化" to "culture/",
        "书画" to "shuhua/index.html",
        "健康" to "health/index.html",
        "军事" to "milpro/index.htm",
        "访谈" to "talking/index.html",
        "视频" to "video/index.html",
        "图片" to "photo/index.htm",
        "政务" to "government/index.html",
        "法治" to "law/index.html",
        "金融" to "money/index.html",
        "汽车" to "auto/index.html",
        "食品" to "food/index.html",
        "房产" to "house/index.html",
        "信息" to "info/index.html",
        "数码" to "digital/index.html",
        "地方" to "local/",
        "旅游" to "travel/index.html",
        "能源" to "energy/index.html",
        "会展" to "expo/index.html",
        "文娱" to "ent/index.html",
        "时尚" to "fashion/index.html",
        "图书" to "book/index.html",
        "公益" to "gongyi/index.html",
        "丝路" to "silkroad/index.html",
        "亚洲" to "asia/chinese/index.html",
        "乡村振兴" to "https://xczx.news.cn/"
    ).map { (name, path) ->
        GeneratedNewsSectionSource(
            publisher = "新华社·$name",
            listingUrl = if (path.startsWith("https://")) path else XINHUA + path,
            site = GeneratedNewsSite.XINHUA
        )
    }

    val all: List<GeneratedNewsSectionSource> = cctvSections + xinhuaSections

    fun parse(
        html: String,
        pageUrl: String,
        source: GeneratedNewsSectionSource
    ): List<GeneratedNewsSectionArticle> = parse(Jsoup.parse(html, pageUrl), source)

    fun parse(
        input: InputStream,
        pageUrl: String,
        source: GeneratedNewsSectionSource
    ): List<GeneratedNewsSectionArticle> = parse(Jsoup.parse(input, null, pageUrl), source)

    private fun parse(
        document: Document,
        source: GeneratedNewsSectionSource
    ): List<GeneratedNewsSectionArticle> {
        return document.select("a[href]").mapNotNull { anchor ->
            val link = anchor.absUrl("href")
            if (!isOriginalArticleUrl(link, source.site)) return@mapNotNull null

            val title = sequenceOf(
                anchor.attr("title").trim(),
                anchor.selectFirst("h1,h2,h3,strong,b,.title,.tit")?.text()?.trim().orEmpty(),
                anchor.text().trim()
            ).firstOrNull { it.isNotBlank() && it.length >= 5 } ?: return@mapNotNull null

            val contextText = sequenceOf(
                anchor.parent()?.text().orEmpty(),
                anchor.parent()?.parent()?.text().orEmpty()
            ).firstOrNull { it.length > title.length && it.length <= 1_000 }.orEmpty()
            val summary = contextText
                .replace(title, "")
                .replace(DATE_IN_TEXT, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(400)
            val date = DATE_IN_URL.find(link)?.value
                ?: DATE_IN_TEXT.find(contextText)?.value
                ?: ""

            GeneratedNewsSectionArticle(
                title = title.take(300),
                link = link,
                publishedAt = normalizeDate(date),
                summary = summary,
                publisher = source.publisher
            )
        }.distinctBy { it.link }
    }

    internal fun isOriginalArticleUrl(link: String, site: GeneratedNewsSite): Boolean {
        val uri = try { URI(link) } catch (_: Exception) { return false }
        if (uri.scheme != "https") return false
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val path = uri.path.orEmpty()
        return when (site) {
            GeneratedNewsSite.CCTV ->
                (host == "cctv.cn" || host.endsWith(".cctv.cn") || host == "cctv.com" || host.endsWith(".cctv.com")) &&
                    Regex("^/20\\d{2}/\\d{2}/\\d{2}/ART[A-Za-z0-9]+\\.shtml$").matches(path)
            GeneratedNewsSite.XINHUA ->
                (host == "news.cn" || host.endsWith(".news.cn")) &&
                    Regex("^/(?:[A-Za-z0-9_-]+/)*20\\d{6}/[A-Fa-f0-9]{32}/c\\.html$").matches(path)
        }
    }

    private fun normalizeDate(value: String): String {
        if (value.isBlank()) return ""
        val normalized = when {
            Regex("^20\\d{6}$").matches(value) ->
                "${value.substring(0, 4)}-${value.substring(4, 6)}-${value.substring(6, 8)}"
            Regex("^20\\d{2}/\\d{2}/\\d{2}$").matches(value) -> value.replace('/', '-')
            else -> value
        }
        return NewsPublicationTime.normalize(normalized)
    }

    private val DATE_IN_URL = Regex("20\\d{2}/\\d{2}/\\d{2}|20\\d{6,8}")
    private val DATE_IN_TEXT = Regex("20\\d{2}[-/]\\d{2}[-/]\\d{2}")
}
