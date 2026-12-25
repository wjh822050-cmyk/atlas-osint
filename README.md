# ATLAS OSINT

ATLAS OSINT is a user-directed public-source collection timeline.

## Included source

- **Reuters · English** — Google News RSS search restricted to `site:reuters.com`, with the English locale (`en-US`). This returns Reuters-domain reporting indexed by Google News; it is not a Reuters-owned API or official Reuters RSS endpoint.
- The Reuters source is added once on first launch. If the user later deletes it, it will not be silently re-added.

## Collection workflow

- Collection runs only when the user taps **手动刷新**. No scheduled polling or background refresh.
- Refresh up to 12 enabled sources concurrently and update each source's result and the timeline as soon as it finishes.
- Show round progress, completed/failed source counts, and newly added article counts.
- Deduplicate by article URL and sort the timeline by publication time.
- Preserve the source list and collected timeline locally.
- Users can add, enable, disable, or remove sources manually.

## Supported input formats

RSS/Atom, JSON/API, JSONL/NDJSON, XML, HTML pages, Sitemap, CSV/TSV, KML, iCalendar/ICS, and plain-text URL lists. Actual extraction depends on the public endpoint's structure.

No AI classifier or impact-rating feature is enabled.

## Build

GitHub Actions builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
