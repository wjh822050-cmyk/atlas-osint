# ATLAS OSINT

ATLAS OSINT is currently a clean Android application foundation.

The previous news-feed, source-subscription, automatic collection, article
classification, archive, and impact-rating implementation has been removed.
This repository intentionally contains no active collection sources or
research features.

## Foundation

- Native Android application module
- Kotlin and Java 17 compilation
- Minimum Android API 26
- Reproducible CI build for debug APKs
- Minimal launcher activity
- No network permission or runtime service dependencies

## Development direction

Future capabilities will be introduced incrementally as independent modules.
The first implementation phase should establish core application architecture,
configuration, persistence boundaries, task lifecycle, and test coverage before
adding research or collection behavior.

## Build

The GitHub Actions workflow builds and verifies the debug APK on pushes to
`main`, pull requests, and manual dispatch.
