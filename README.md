# ATLAS OSINT

ATLAS OSINT is being rebuilt as a personal public-information collection platform.

## Current app function

- Gulf News is connected through its RSS endpoint: https://gulfnews.com/stories.rss
- Latest entries are sorted by publication time (newest first) in one vertically scrolling timeline.
- Tap an entry to open the original Gulf News article.
- Refresh is manual; network access runs off the UI thread.
- The app currently has one connected source. This is a first working source/timeline slice, not yet the broad automated collection engine.

## Build

GitHub Actions builds and verifies the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
