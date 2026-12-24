# ATLAS OSINT

ATLAS OSINT is a personal public-information collection foundation.

## Current source state

- The source registry is empty; no publisher or feed is configured.
- No source-specific collector is active.
- The manual refresh entry point and collection framework are retained.
- RSS parsing, deduplication, publication-time sorting, and background executors remain available for future source registration.
- Refreshing an empty registry reports that there is nothing configured to collect.

## Build

GitHub Actions builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
