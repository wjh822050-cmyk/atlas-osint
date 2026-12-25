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
- Bounded scheduler designed for up to 1,000 configured source tasks per batch: 16 simultaneous network requests globally, with at most 12 requests to the same host; remaining tasks wait in a bounded queue. This avoids launching 1,000 sockets/threads on a phone or overwhelming a single publisher.
- Current CNA configuration contains 11 real official RSS category feeds. The 1,000-task capacity is an engine limit, not a claim that 1,000 CNA feeds exist.
- RSS/Atom parsing for headlines, feed-provided summaries, original article URLs, GUIDs and publication dates.
- Faster network path: streaming XML parsing through a buffered input stream, Android HTTP gzip support, shorter connection/read timeouts, and UI list rendering batched every three completed feeds (with the newest 250 articles rendered to keep the screen responsive).
- Deduplication, newest-first timeline, local persistence, and opening the original report in the browser.
- No unrelated sources, AI, rating, login, or background collection.
- Displays CNA attribution and does not fetch or reproduce full article text.

CNA RSS terms: https://www.cna.com.tw/about/rss.aspx. CNA specifies personal/non-commercial use, attribution, and limits RSS content to headlines, introductions, article links and lead-image links.