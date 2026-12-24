# ATLAS OSINT

ATLAS OSINT is a personal public-information collection platform.

## Current app state

- All registered information sources have been cleared.
- No publisher, RSS feed, OPML directory, or external source is configured.
- The manual refresh entry point and collection pipeline are retained.
- The reusable RSS fetcher, parser, deduplication, publication-time sorting, and background executors remain in place for future source registration.
- An empty source registry is intentional; refresh reports that there is nothing configured to collect.

## Build

GitHub Actions builds and verifies the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
