# ATLAS OSINT

A manual public-information feed reader.

## Current features

- Add and remove user-defined RSS / Atom feed URLs.
- Manual refresh only; no automatic polling or background collection.
- Concurrent feed fetching with per-source progress and failure counts.
- RSS 2.0 and Atom entry parsing, title/link/summary/publication date extraction.
- Deduplication by canonical article URL and newest-first timeline.
- Locally persist source configuration and collected article metadata.

## Scope

Starts with an empty source list. No default publishers, rating system, AI classifier, or preconfigured collection targets. Sources are added by the user.
