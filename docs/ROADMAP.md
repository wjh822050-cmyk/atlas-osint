# ATLAS OSINT — Personal Edition Roadmap

This roadmap defines the personal adaptation of a professional global OSINT platform. The goal is meaningful intelligence capability at individual scale, not a miniature national-agency infrastructure.

A feature is complete only when the user flow works, failure states are handled, and automated tests or documented manual verification support the claim.

## Product priorities

### P0 — Trustworthy personal foundation
- [x] Correct project documentation and keep status claims current.
- [x] Android evidence library UI: create, view, edit, delete, search, and source-type filters.
- [x] Safe Android and backend schema migrations; preserve existing records.
- [x] Local Android export and checksum-validated restore path; PostgreSQL backup/restore scripts added for self-hosted Compose use.
- [x] Clear offline state and robust handling of invalid/unavailable URLs.
- [x] Expand Android and backend tests around database, configuration, migration, backup, and error-handling logic.

### P1 — Global public-source search
- [ ] Unified search interface with source/provider filters and date ranges.
- [ ] Start with a small set of stable, documented sources: GDELT/news feeds, OpenAlex/Crossref, SEC EDGAR, and selected government open-data portals.
- [ ] Show provider, original URL, publication date when known, collection time, and search limitations.
- [ ] Per-provider timeout, rate limiting, retry, and graceful partial results.
- [ ] Save a result directly into the evidence library.
- [ ] Deterministic fixture-based tests; do not make CI depend on live external providers.

### P2 — Evidence verification and dossiers
- [ ] Evidence review states: unreviewed, corroborated, disputed, rejected.
- [ ] Record source reliability separately from claim credibility and analyst confidence.
- [ ] Entity dossiers for organizations, companies, public figures, places, and events.
- [ ] Link entity mentions and claims to supporting evidence.
- [ ] Basic event timeline with dates, locations when publicly sourced, and citations.
- [ ] Avoid representing an inferred relationship as an established fact.

### P3 — Monitoring and reporting
- [ ] User-defined topic/entity/source watchlists.
- [ ] Scheduled checks only where a dependable scheduler is available; otherwise provide manual refresh.
- [ ] Change detection and duplicate alert suppression.
- [ ] Notifications with source links and timestamps.
- [ ] Report editor/export with citations, methodology, uncertainty, and limitations.

### P4 — Optional private sync
- [ ] Add backend sync only after local-first workflows are dependable.
- [ ] Secure single-user authentication and authorization; do not rely on a shared hard-coded API key for a public deployment.
- [ ] Idempotent sync, conflict handling, and explicit sync status.
- [ ] TLS, managed secrets, backups, and restore testing before exposing any service to the internet.
- [ ] Keep the app useful when the service is offline.

## Explicitly out of scope unless a demonstrated need emerges

- Multi-region clusters and complex failover orchestration.
- Distributed message brokers and large worker fleets.
- Dedicated data-center infrastructure.
- Expensive commercial intelligence feeds.
- Real-time massive-scale graph analytics.
- Complex multi-tenant enterprise roles and approval workflows.
- AI claims presented as verified facts.

## Current implementation baseline

- Native Android Kotlin/Jetpack Compose foundation exists.
- Local SQLite v3 stores evidence, entities, and evidence/entity mentions; legacy evidence rows migrate without being discarded.
- Local evidence CRUD and search methods exist; the screen supports save, list, edit, delete, text search, source-type filters, export, and restore. Entity/mention records are available in the local data layer; a dedicated entity-management screen remains future UI work.
- JSON backup includes evidence, entities, and relationships, with checksum validation and transactional restore. Backups are not encrypted.
- Android logging, crash recording, validated-connectivity monitoring, bounded retry policy, non-secret runtime configuration, and an HTTP client are implemented. Bounded retries are exercised by the backend health-check request; data sync and public-source requests are not implemented.
- FastAPI/PostgreSQL includes versioned Alembic migrations, structured request logs, liveness/readiness checks, and Compose PostgreSQL backup/restore scripts.
- Real public-source search, verification, monitoring, report generation, encrypted storage, and production sync are not yet complete.

## Definition of done

A feature must:
1. Work end-to-end in the Android app or backend workflow.
2. Display source and provenance where applicable.
3. Handle offline, empty, invalid, timeout, and partial-failure states.
4. Protect user data and preserve it through upgrades.
5. Have automated tests for critical logic and a verified Android build.
6. Be described accurately; planned work must never be labelled complete.


## Stage 2 — Core infrastructure status

Stage 2 implementation is underway. The core contract, Android local schema and migrations, backend Alembic migrations, local backup/restore, structured logs, crash capture, connectivity monitoring/retry policy, configuration store, and package boundaries have been added. Acceptance still depends on the latest shared commit passing Android unit tests + APK build and backend tests. Known boundaries: local/backup data is not encrypted until Stage 8; the live retry flow currently covers only the backend health check, not data sync or source collection; PostgreSQL backup scripts require the user's own Compose database and off-device backup retention.


## Stage 3 — Global public-source collection status

- [x] Initial source registry catalogue for GDELT, OpenAlex, Crossref, U.S. SEC EDGAR, and Data.gov.
- [x] Authenticated backend read endpoint `GET /v1/sources` with optional category filtering.
- [x] Catalogue entries explicitly remain disabled and marked `catalogued_not_connected`; listing a provider is not a working connector.
- [x] Verify the registry endpoint with backend CI (commit 1ed947a; run 47744252827).
- [x] Implement the first provider adapter: GDELT DOC 2.0 article search.
- [x] Add authenticated `POST /v1/collect/gdelt` with bounded query/window/result limits.
- [x] Normalize article URLs, titles, publication timestamps, provider provenance, and SHA-256 fingerprints.
- [x] Add a five-second minimum request interval, bounded retry for timeouts/429/5xx, and safe provider error handling.
- [x] Deduplicate by original article URL before saving to the evidence table.
- [ ] Verify the adapter and persistence with deterministic fixture tests in backend CI.
- [ ] Perform a controlled live-provider smoke test; GDELT may throttle requests.
- [ ] Integrate collected results with the Android evidence library.

The initial registry is metadata only. It does not contact providers, collect data, or imply that provider terms and rate limits have been exhaustively reviewed. Before enabling each connector, verify its current official documentation and usage requirements.


GDELT connector boundary: this adapter uses the DOC 2.0 ArtList endpoint for recent article search only. It requests at most 50 results per call and accepts a bounded set of time windows. It stores source name/type, original article URL, publication/collection timestamps, provider metadata in the excerpt, and a SHA-256 fingerprint. Fixture tests are offline; a passing CI run does not prove live GDELT availability. The upstream service is rate-limited, so requests are serialized with a minimum five-second interval and retries are bounded.
