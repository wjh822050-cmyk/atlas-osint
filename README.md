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
