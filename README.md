# ATLAS OSINT

ATLAS OSINT is an Android app for following public information feeds.

## Current functionality

- Combined X public timeline for `@sentdefender` and `@Osinttechnical`
- Posts are merged, deduplicated, sorted by publication time, and labeled with their source account
- Manual refresh and periodic background refresh
- Previously saved timeline items remain available locally

The investigation-task workflow has been removed, including task creation and details, research-question decomposition, source-collection planning, and their local database. The obsolete task database is deleted when the updated app starts.

## Build

The GitHub Actions workflow builds and verifies the debug APK on pushes to `main`, pull requests, and manual dispatch.


## ISW public content

- English public research and analysis, conflict maps and geospatial products, newsroom items, public project pages, and public staff profiles.
- Uses ISW's first-party public WordPress REST API; stores titles, dates, excerpts, and canonical source links in the unified timeline.
- Refreshes recent entries and progressively scans older archive pages while preserving locally saved history.


## NTD Television multilingual public sources

- Integrates NTD English RSS and public sections; Traditional and Simplified Chinese editions; French, Russian, Japanese, Korean, Hebrew and Swedish public editions.
- Adds NTD en español public Rumble channel.
- Adds the official Vietnamese edition URL as a retryable source; its origin returned HTTP 520 during the current verification, so ingestion remains unverified until the site responds.
- Uses public first-party WordPress REST APIs for French, Korean and Hebrew, RSS for English, and public category/archive pages for other editions.
- Stores original-language title, language, section, publication time when supplied, excerpt and canonical source URL; deduplicates and preserves local history.
- HTML archive discovery advances through a persisted frontier in batches to avoid a large first-run request burst.
- No login, paywall or access-control bypass; no claim that inaccessible or blocked pages were collected.
