# ATLAS OSINT

ATLAS OSINT is currently an intentionally minimal Android application shell.

## Current state

- Displays only the app identity and a minimal placeholder screen.
- No source subscriptions or collection.
- No RSS, X, NTD, background refresh, or manual refresh.
- No investigation tasks, rating, analysis, or feed timeline.
- Retired feed preferences and the obsolete investigation database are cleared on launch.
- Android build and APK artifact workflow are retained.

This shell is the clean starting point for designing and implementing the personal, broad-coverage public-information platform in separate, testable stages.

## Build

GitHub Actions builds and verifies the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
