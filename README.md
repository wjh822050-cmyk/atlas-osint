# ATLAS OSINT

ATLAS OSINT is an Android app for collecting and following public information sources.

## Current functionality

- Unified chronological timeline for NTD public content and the existing X feeds
- NTD language editions: English, Chinese, French, Korean, Japanese, Russian, Vietnamese, Hebrew, Swedish, and Indonesian
- NTD collection through public WordPress REST endpoints where available, RSS/Atom feeds, and public sitemap fallback
- Resumable archive backfill using per-language pagination cursors; older pages are revisited over repeated refreshes
- Existing X public timeline for `@sentdefender` and `@Osinttechnical`
- Deduplication, publication-time sorting, source labels, manual refresh, and periodic background refresh
- Previously collected items remain available locally

NTD source coverage is best-effort and endpoint-dependent. A language site or platform that blocks public access, does not expose a supported feed/API, or is not yet verified is not represented as fully collected. Public social/video platform profiles and their historical media archives still require separate verified source adapters.

## Build

The GitHub Actions workflow builds and verifies the debug APK on pushes to `main`, pull requests, and manual dispatch.
