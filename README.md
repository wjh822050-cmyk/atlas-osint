# ATLAS OSINT

ATLAS OSINT is being rebuilt as a personal public-information collection platform.

## Current app function

- People's Daily RSS channels are discovered from its official OPML directory, with fallback feeds.
- MOFCOM public-information feeds are added through the documented RSSHub government route: news releases, policy releases, policy interpretation, statistics, international trade/economy, and overseas reporting.
- MOFCOM RSS items link to the original MOFCOM article where the upstream feed supplies that link.
- All collected entries are deduplicated and sorted by publication time (newest first) in one vertically scrolling timeline.
- Refresh is manual; network access runs off the UI thread.
- MOFCOM's separate open-data catalog (131 datasets / 48 data interfaces at the time of the latest checked catalog) and Business Data Center are official additional data surfaces, but are not yet ingested as structured datasets by this RSS timeline. They must not be described as fully integrated until their catalog pagination, downloadable files, and data interfaces are implemented and verified.

## Build

GitHub Actions builds and verifies the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
