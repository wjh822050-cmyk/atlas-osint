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


## NTD Television multilingual public sources

- Integrates Traditional and Simplified Chinese, English, French, Russian, Japanese, Korean, Hebrew, Swedish and Spanish public editions; Vietnamese remains a retryable official entry but returned HTTP 520 during verification.
- Uses official RSS, first-party WordPress REST APIs, public category/archive pages, and verified public YouTube Atom feeds (English, Chinese, Japanese, French, Hebrew and Swedish).
- Adds public Telegram previews for English, Chinese, French and Hebrew, plus public Rumble channels for English, Spanish and Hebrew.
- Collects publicly exposed articles, program/video listings and platform post metadata; stores original-language title, language, section, publication time when supplied, excerpt and canonical source URL; deduplicates and preserves local history.
- HTML archive discovery advances through a persisted frontier in batches to avoid a large first-run request burst.
- YouTube's public Atom feed provides recent uploads, not a complete historical video archive. Social pages requiring sign-in, paid access or other access controls are not bypassed. Persian was referenced in older NTD descriptions but no current official public Persian endpoint was verified in this pass.


## Reuters multilingual public-source discovery

- Adds Reuters public web-index discovery for the 12 language families Reuters Agency says it distributes: English, Arabic, Portuguese, French, German, Italian, Japanese, Spanish, Russian, Turkish, Korean and Chinese (simplified/traditional regional search editions).
- Uses Google News RSS search scoped to Reuters.com because Reuters' former open public RSS feeds were discontinued; preserves the original result title, edition locale, section label, publication time when supplied, summary and source link.
- Searches general Reuters reporting plus publicly indexed investigations, fact checks, graphics, pictures, video, podcasts and interactive content.
- Merges results into the existing chronological timeline, deduplicates links and stores local history; refreshes automatically and manually.
- Scope limitation: this is public search-index discovery, not Reuters' complete licensed newswire or authenticated Reuters Connect/RSS delivery. Paywalled full text and subscriber-only media are not copied or bypassed. Search indexing and language edition availability can vary.
