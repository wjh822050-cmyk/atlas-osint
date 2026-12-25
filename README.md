# ATLAS OSINT

Android app for user-triggered public news collection, retaining the Central News Agency (中央通訊社 / CNA) Traditional Chinese RSS coverage and adding Reuters and Associated Press English reporting, plus Xinhua Simplified Chinese reporting.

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

### Xinhua News Agency — Simplified Chinese

The following eight Xinhuanet RSS categories are configured for Chinese-language reporting:

- 时政: https://www.xinhuanet.com/politics/news_politics.xml
- 国际: https://www.xinhuanet.com/world/news_world.xml
- 军事: https://www.xinhuanet.com/mil/news_mil.xml
- 财经: https://www.xinhuanet.com/finance/news_finance.xml
- 金融: https://www.xinhuanet.com/fortune/news_fortune.xml
- 科技: https://www.xinhuanet.com/tech/news_tech.xml
- 法治: https://www.xinhuanet.com/legal/news_legal.xml
- 地方: https://www.xinhuanet.com/local/news_province.xml

These feed URLs are listed on Xinhuanet's official link page. They are legacy XML feed paths; the app will report an individual source as failed if an endpoint is retired or inaccessible.

## Collection behavior

- Manual refresh only; no scheduled or background polling.
- 21 configured feeds: 11 CNA categories, Reuters English, Associated Press English, and 8 Xinhua Simplified Chinese categories.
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
