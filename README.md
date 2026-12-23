# ATLAS OSINT

ATLAS OSINT is an Android app for following public information feeds.

## Current functionality

- Combined X public timeline for `@sentdefender` and `@Osinttechnical`
- Posts are merged, deduplicated, sorted by publication time, and labeled with their source account
- Manual refresh only; opening the app reads the local timeline without starting network collection
- Previously saved timeline items remain available locally

The investigation-task workflow has been removed, including task creation and details, research-question decomposition, source-collection planning, and their local database. The obsolete task database is deleted when the updated app starts.

## Build

The GitHub Actions workflow builds and verifies the debug APK on pushes to `main`, pull requests, and manual dispatch.


## ISW public content

- English public research and analysis, conflict maps and geospatial products, newsroom items, public project pages, and public staff profiles.
- Uses ISW's first-party public WordPress REST API; stores titles, dates, excerpts, and canonical source links in the unified timeline.
- Refreshes recent entries and progressively scans older archive pages while preserving locally saved history.


## NTD Television — multilingual public-source coverage

- Official NTD editions and regional sites: English, Traditional/Simplified Chinese, Asia-Pacific Chinese, French, Russian, Japanese, Korean, Vietnamese, Indonesian, Ukrainian, Hebrew and Swedish; the Canadian English site is included separately.
- Discover public sitemap declarations from robots.txt and common sitemap indexes; follow nested sitemaps and persist historical URL cursors instead of relying only on manually selected category pages.
- Parse public article metadata and body excerpts plus video/image/news sitemap metadata; crawl public section links, program pages, livestream/TV schedules and archive pagination.
- Add official public video sources: verified NTD YouTube channels and NTD Asia-Pacific channel; add public Rumble, Telegram, Facebook, X, Instagram, LinkedIn and Gan Jing World profile/page entry points. Spanish-language NTD social/video entry points are included where publicly accessible; no unverified playlist is treated as a feed.
- Use first-party public WordPress APIs where available, with sitemap/HTML discovery as the cross-site fallback. Preserve original language, section, title, publication time, excerpt and canonical URL; deduplicate and retain local history.
- HTML/sitemap crawling uses 8 concurrent workers, up to 120 pages per manual refresh, and persisted 50-entry sitemap cursors. The first manual refresh seeds all regional sitemap entry points; archive backfill then continues from the saved queue.
- Collect only publicly accessible material. Sign-in-only, paid/subscriber-only, blocked or access-controlled content is not bypassed. A platform's public feed may expose recent posts rather than its complete historical archive.

## Reuters multilingual public-source discovery

- Adds Reuters public web-index discovery for the 12 language families Reuters Agency says it distributes: English, Arabic, Portuguese, French, German, Italian, Japanese, Spanish, Russian, Turkish, Korean and Chinese (simplified/traditional regional search editions).
- Uses Google News RSS search scoped to Reuters.com because Reuters' former open public RSS feeds were discontinued; preserves the original result title, edition locale, section label, publication time when supplied, summary and source link.
- Searches general Reuters reporting plus publicly indexed investigations, fact checks, graphics, pictures, video, podcasts and interactive content.
- Merges results into the existing chronological timeline, deduplicates links and stores local history; refreshes only when the user manually requests it.
- Scope limitation: this is public search-index discovery, not Reuters' complete licensed newswire or authenticated Reuters Connect/RSS delivery. Paywalled full text and subscriber-only media are not copied or bypassed. Search indexing and language edition availability can vary.
