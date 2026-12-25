# ATLAS OSINT

ATLAS OSINT is a user-directed public-source collection timeline.

## Current workflow

- Keep the existing specified-source workflow: add a source with its name, public URL, and source format; enable, disable, or remove it.
- Collection runs only when the user taps **手动刷新**. No scheduled polling or background refresh.
- Refresh up to 12 enabled sources concurrently and update each source's result and the timeline as soon as it finishes.
- Show round progress, completed/failed source counts, and newly added article counts.
- Deduplicate by original article URL and sort the timeline by publication time.
- Preserve the source list and collected timeline locally.

## Supported input formats

RSS/Atom, JSON/API, JSONL/NDJSON, XML, HTML pages, Sitemap, CSV/TSV, KML, iCalendar/ICS, and plain-text URL lists. Actual extraction depends on the public endpoint's structure.

No default publisher list, AI classifier, or impact-rating feature is enabled. The user controls which sources are specified and when a manual refresh runs.
