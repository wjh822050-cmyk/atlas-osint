# ATLAS OSINT

Android app for user-triggered public news collection, retaining the Central News Agency (中央通訊社 / CNA) Traditional Chinese RSS coverage and adding Reuters and Associated Press English reporting.

## Sources

### Central News Agency — Traditional Chinese

All 11 official Traditional Chinese RSS categories remain enabled:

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

### Reuters — English

- English reporting feed: https://news.google.com/rss/search?q=site%3Areuters.com&hl=en-US&gl=US&ceid=US%3Aen
- This is a Google News RSS search restricted to Reuters-domain results and English locale. It is not a Reuters-owned API or official Reuters RSS endpoint.

### Associated Press — English

- English reporting feed: https://flipboard.com/@AssociatedPress.rss
- This is the RSS feed of the Associated Press's Flipboard publisher account, not an AP Media API. It collects AP-published items available through that account.

### Xinhua News — Simplified Chinese

- RSS feed: https://news.google.com/rss/search?q=site%3Anews.cn&hl=zh-CN&gl=CN&ceid=CN%3Azh-Hans
- This is a Google News RSS search restricted to `news.cn` in Simplified Chinese, not an official Xinhua RSS/API. Live validation on 2026-12-25 returned current Xinhua-attributed items and the tested item redirected to its original `news.cn` article. Google states this feed is for personal, non-commercial feed-reader use only.

## Collection behavior

- Manual refresh only; no scheduled or background polling.
- 14 configured feeds: 11 CNA categories plus Reuters English, Associated Press English, and Xinhua Simplified Chinese.
- Bounded executor supports up to 1,000 queued source tasks, with 8 global concurrent requests and at most 3 concurrent requests per host.
- Retry transient feed failures up to three attempts.
- Stream-parse RSS/Atom headlines, summaries, original article URLs, GUIDs and publication dates.
- Deduplicate by GUID (falling back to article URL), retain locally, and display newest-first.
- Display source attribution separately for CNA, Reuters, Associated Press and Xinhua.
- No AI classifier, impact rating, login, or background collection.
- Opens the original publisher article link; it does not reproduce full article text.

## Build

Run unit tests and assemble the debug APK:

`gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug`
