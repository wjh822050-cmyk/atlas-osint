package com.atlasosint.app

internal object CentralNewsCollector {
    // Official CNA RSS feeds. Personal, non-commercial use only, subject to CNA's published RSS terms.
    // The entertainment/stars feed is intentionally excluded from routine collection.
    val sources = listOf(
        "中央通訊社·政治" to "https://feeds.feedburner.com/rsscna/politics",
        "中央通訊社·國際" to "https://feeds.feedburner.com/rsscna/intworld",
        "中央通訊社·兩岸" to "https://feeds.feedburner.com/rsscna/mainland",
        "中央通訊社·產經證券" to "https://feeds.feedburner.com/rsscna/finance",
        "中央通訊社·科技" to "https://feeds.feedburner.com/rsscna/technology",
        "中央通訊社·生活" to "https://feeds.feedburner.com/rsscna/lifehealth",
        "中央通訊社·社會" to "https://feeds.feedburner.com/rsscna/social",
        "中央通訊社·地方" to "https://feeds.feedburner.com/rsscna/local",
        "中央通訊社·文化" to "https://feeds.feedburner.com/rsscna/culture",
        "中央通訊社·運動" to "https://feeds.feedburner.com/rsscna/sport"
    )
}
