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
- `GET /api/v1/articles` — most recently collected items (up to 200)

## Current integrated capabilities

- Cloud-hosted process independent of the Android app lifecycle.
- Persistent source and article JSONL storage in a named volume.
- Durable append-only crawler task journal with crash recovery, bounded retries, exponential backoff and dead-letter state.
- Per-site request scheduling persisted across restarts and cancellation-aware waits.
- Scheduled discovery and collection loops.
- Seeded bootstrap domains, HTML RSS/Atom autodiscovery.
- Extensible source connector registry for RSS, Atom, JSON Feed, generic JSON API documents, embedded JSON-LD, CSV datasets, iCalendar events, HTML pages and Sitemap crawling.
- Bounded response size, request timeout, redirect limit and private/local IP rejection.
- Health endpoint, container restart policy and CI tests.

## Important scope boundary

This is the first integrated cloud runtime, not a claim of complete global coverage. The seed list is only a bootstrap. Discovery is limited to publicly reachable links and feeds found from those seeds; it is not a universal web index. Search-engine connectors, social-platform public interfaces, document extraction, richer sitemap crawling, language processing, entity/event correlation, authentication, retention controls, and Android-to-cloud configuration remain follow-up engineering. Respect robots.txt, site terms, copyright, rate limits and access controls; do not bypass logins or paywalls.

Data is stored under the persistent `/data` volume. Back up that volume before upgrades. The crawler task journal is append-only; journal compaction and queue observability are follow-up work.
