# ATLAS OSINT

ATLAS OSINT is a personal public-information collection foundation.

## Current source state

- All registered information sources are cleared.
- No publisher, RSS feed, OPML directory, or external source is configured.
- The manual refresh entry point and collection framework are retained.
- RSS parsing, deduplication, publication-time sorting, and background executors remain available for future source registration.
- An empty source registry is intentional; refreshing reports that there is nothing configured to collect.

## Build

GitHub Actions builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
