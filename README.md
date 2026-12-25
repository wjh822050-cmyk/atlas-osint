# ATLAS OSINT

Android app for collecting Traditional Chinese news reports from Taiwan's Central News Agency (中央通訊社 / CNA).

## Official CNA RSS scope

Only CNA's official Traditional Chinese RSS service is configured. All 11 categories published on CNA's RSS service are included:

- 政治: https://feeds.feedburner.com/rsscna/politics
- 國際: https://feeds.feedburner.com/rsscna/intworld
- 兩岸: https://feeds.feedburner.com/rsscna/mainland
- 產經證券: https://feeds.feedburner.com/rsscna/finance
- 科技: https://feeds.feedburner.com/rsscna/technology
- 生活: https://feeds.feedburner.com/rsscna/lifehealth
- 社會: https://feeds.feedburner.com/rsscna/social
- 地方: https://feeds.feedburner.com/rsscna/local
- 文化: https://feeds.feedburner.com/rsscna/culture
- 運動: https://feeds.feedburner.com/rsscna/sport
- 娛樂: https://feeds.feedburner.com/rsscna/stars

## Included behavior

- Manual refresh of all 11 feeds, showing per-feed completion and success/failure counts.
- RSS/Atom parsing for headlines, feed-provided summaries, original article URLs, GUIDs and publication dates.
- Deduplication, newest-first timeline, local persistence, and opening the original report in the browser.
- No unrelated sources, AI, rating, login, or background collection.
- Displays CNA attribution and does not fetch or reproduce full article text.

CNA RSS terms: https://www.cna.com.tw/about/rss.aspx. CNA specifies personal/non-commercial use, attribution, and limits RSS content to headlines, introductions, article links and lead-image links.