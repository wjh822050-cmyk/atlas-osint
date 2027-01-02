package com.atlasosint.app

internal data class NewsFeed(val name: String, val url: String)

internal object NewsFeedCatalog {
    val feeds: List<NewsFeed> = listOf(
        NewsFeed("中央社 CNA（两岸新闻，官方繁体中文 RSS）", "https://feeds.feedburner.com/rsscna/mainland"),
        NewsFeed("台湾大陆委员会（官方新闻）", "https://www.mac.gov.tw/OpenData.aspx?SN=FB01D469347C76A7"),
        NewsFeed("台湾海巡署（官方新闻 RSS）", "https://www.cga.gov.tw/GipOpen/wSite/rss?ctNode=650&mp=999"),
        NewsFeed("台湾国防部（官方动态，Google News 站点限定）", "https://news.google.com/rss/search?q=site%3Amnd.gov.tw%2Fnews%2F+when%3A7d&hl=zh-TW&gl=TW&ceid=TW%3Azh-Hant"),
        NewsFeed("台海局势（国际媒体定向检索 RSS）", "https://news.google.com/rss/search?q=%28%22Taiwan+Strait%22+OR+%22cross-strait%22+OR+%22Taiwan+military%22+OR+%22PLA+Taiwan%22+OR+ADIZ%29+when%3A7d&hl=en-US&gl=US&ceid=US%3Aen"),
        NewsFeed("海峡时报（台湾与台海报道，站点限定）", "https://news.google.com/rss/search?q=site%3Astraitstimes.com+%28Taiwan+OR+%22Taiwan+Strait%22+OR+%22cross-strait%22%29+when%3A7d&hl=en-SG&gl=SG&ceid=SG%3Aen"),
        NewsFeed("聚焦中国（台湾与台海报道，站点限定）", "https://news.google.com/rss/search?q=site%3Achinafocus.news+%28Taiwan+OR+%22Taiwan+Strait%22+OR+%E5%8F%B0%E6%B5%B7+OR+%E4%B8%A4%E5%B2%B8%29+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans"),
        NewsFeed("中国国防部（涉台与台海动态，站点限定）", "https://news.google.com/rss/search?q=site%3Amod.gov.cn+%28%E5%8F%B0%E6%B9%BE+OR+%E5%8F%B0%E6%B5%B7+OR+%E4%B8%A4%E5%B2%B8%29+when%3A7d&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans")
    )

    private val directTerms = listOf(
        "台海", "台湾海峡", "臺灣海峽", "两岸关系", "兩岸關係",
        "台海局势", "台海局勢", "taiwan strait", "cross-strait", "cross strait",
        "pla taiwan", "taiwan military", "taiwan defense", "taiwan defence",
        "taiwan drills", "taiwan exercise", "taiwan adiz", "taiwan airspace",
        "taiwan coast guard", "taiwan blockade"
    )

    private val taiwanTerms = listOf("台湾", "臺灣", "taiwan")
    private val contextTerms = listOf(
        "军", "軍", "防务", "防務", "国防", "國防", "演习", "演習", "军演", "軍演",
        "军机", "軍機", "军舰", "軍艦", "海警", "中线", "中線", "导弹", "導彈",
        "封锁", "封鎖", "战区", "戰區", "海上执法", "海上執法",
        "military", "defen", "naval", "aircraft", "airspace", "exercise", "drill",
        "patrol", "adiz", "coast guard", "missile", "blockade", "deployment",
        "warship", "security", "strait", "cross-strait"
    )

    fun isTaiwanStraitRelated(title: String, summary: String): Boolean {
        val text = (title + " " + summary).lowercase(java.util.Locale.ROOT)
        if (directTerms.any { text.contains(it) }) return true
        return taiwanTerms.any { text.contains(it) } &&
            contextTerms.any { text.contains(it.lowercase(java.util.Locale.ROOT)) }
    }

    fun isCurrentFeedSource(source: String): Boolean {
        val names = source.split(" · ").map { it.trim() }.filter { it.isNotBlank() }
        return names.isNotEmpty() && names.all { name -> feeds.any { it.name == name } }
    }
}
