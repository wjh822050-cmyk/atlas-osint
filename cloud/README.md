# ATLAS OSINT Cloud Core

A provider-neutral, self-hosted cloud service foundation for the ATLAS OSINT platform.

## Run on a cloud VPS

Requirements: Docker Engine with the Compose plugin. Copy this directory to a Linux VPS, then run:

```sh
docker compose -f compose.yaml up -d --build
docker compose -f compose.yaml logs -f
```

The service binds to 127.0.0.1:8080 on the host by default. Put a TLS reverse proxy and authentication layer in front of it before exposing it publicly.

## Endpoints

- `GET /healthz` — container health check
- `GET /api/v1/status` — runtime and ingestion counts
- `GET /api/v1/articles?limit=50&cursor=...` — indexed, cursor-paginated timeline (50 items by default; up to 200)\n- `POST /api/v1/refresh` — starts a non-blocking collection run and returns `202 Accepted`

## Current integrated capabilities

- Cloud-hosted process independent of the Android app lifecycle.
- Persistent source registry plus indexed SQLite article storage in a named volume; legacy article JSONL is imported once into SQLite on first startup.
- Durable append-only crawler task journal with crash recovery, bounded retries, exponential backoff and dead-letter state.
- Per-site request scheduling persisted across restarts and cancellation-aware waits.
- Scheduled discovery and collection loops, plus a non-blocking `POST /api/v1/refresh` endpoint that returns immediately and prevents overlapping manual refresh requests.\n- Bounded concurrent source collection (default 6 workers, configurable up to 16) with a shared collection lease so scheduled and manual runs do not overlap.
- Seeded bootstrap domains, HTML RSS/Atom autodiscovery.
- Extensible source connector registry for RSS, Atom, JSON Feed, generic JSON API documents, embedded JSON-LD, CSV datasets, iCalendar events, HTML pages and Sitemap crawling.
- Specialized public API adapters for the US government CKAN catalog, World Bank indicator API, Crossref, OpenAlex, USGS GeoJSON, NASA EONET, Mastodon, Bluesky, Reddit public JSON feeds and PeerTube public video APIs.
- Structured-link autodiscovery for RSS/Atom, JSON Feed, ActivityPub JSON, GeoJSON, CSV, iCalendar and explicitly declared JSON API links.
- Normalized resource metadata for platform, resource type, public media URL, thumbnail URL and page language; Open Graph metadata is extracted during collection and page crawling.
- Bounded response size, request timeout, redirect limit and private/local IP rejection.
- Per-source health registry with last success/attempt, HTTP status, ETag/Last-Modified, consecutive failures, exponential retry backoff and next fetch time.
- Conditional HTTP requests (ETag/Last-Modified), bounded API pagination and persisted historical backfill cursors.
- Indexed keyset/cursor timeline pagination (`limit`/`cursor`) backed by a `(sort_ns, id)` index; page reads load only the requested 50-item batch by default. Source inventory remains available at `GET /api/v1/sources`.
- Catalog resource expansion from CKAN package search results; World Bank, Crossref, OpenAlex, Reddit, Bluesky and PeerTube-style cursor/offset pagination where the API exposes it.
- Historical backfill advances at most 10 pages per source per collection cycle; the continuation URL is persisted so a restart resumes from the next page.
- Android client reads the cloud timeline API using stable cursor pagination, displays the chronological feed, opens source URLs, loads older pages on demand, and asks the cloud service to start a non-blocking collection run when the user taps Refresh. The 60-second timer only refreshes the visible timeline. Its HTTPS base URL remains deliberately blank until a real server endpoint is configured.
- Health endpoint, container restart policy and CI tests.

## Important scope boundary

This is the first integrated cloud runtime, not a claim of complete global coverage. The seed list is only a bootstrap. Discovery is limited to publicly reachable links and feeds found from those seeds; it is not a universal web index. Coverage remains adapter-scoped, not universal: Bluesky search is query-scoped, Mastodon public timelines are instance-scoped, and YouTube media discovery requires public channel/video links or feeds. Private posts, authenticated timelines, login walls and paywalls are not accessed. Additional government catalog adapters, more social/video providers, document/PDF extraction, language processing, entity/event correlation, API authentication, retention controls, production deployment and Android endpoint configuration remain follow-up engineering. The Android UI client is implemented but cannot connect until a real HTTPS deployment URL is supplied in the manifest metadata. Respect robots.txt, site terms, copyright, rate limits and access controls; do not bypass logins or paywalls.

Data is stored under the persistent `/data` volume. Back up that volume before upgrades. The crawler task journal is append-only; journal compaction and queue observability are follow-up work.
