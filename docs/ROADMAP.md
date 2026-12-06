# ATLAS OSINT — Personal Edition Roadmap

This roadmap defines the personal adaptation of a professional global OSINT platform. The goal is meaningful intelligence capability at individual scale, not a miniature national-agency infrastructure.

A feature is complete only when the user flow works, failure states are handled, and automated tests or documented manual verification support the claim.

## Product priorities

### P0 — Trustworthy personal foundation
- [ ] Correct project documentation and keep status claims current.
- [ ] Android evidence library: create, view, edit, delete, search, and useful filters.
- [ ] Encrypt sensitive local evidence and notes using a maintained Android-compatible approach and Android Keystore-backed key protection.
- [ ] Safe database migrations; never silently discard user data.
- [ ] Export and backup, plus a tested restore path.
- [ ] Clear offline state and robust handling of invalid/unavailable URLs.
- [ ] Expand Android and backend tests around actual user workflows.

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

## Current verified baseline

- Native Android Kotlin/Jetpack Compose foundation exists.
- Local SQLite evidence create/list flow exists; it is not encrypted and has limited management features.
- FastAPI/PostgreSQL scaffold exists with basic API-key authentication.
- GitHub Actions workflows build a debug APK and run a small backend test suite.
- Real public-source search, verification, monitoring, reporting, encrypted storage, and production sync are not yet complete.

## Definition of done

A feature must:
1. Work end-to-end in the Android app or backend workflow.
2. Display source and provenance where applicable.
3. Handle offline, empty, invalid, timeout, and partial-failure states.
4. Protect user data and preserve it through upgrades.
5. Have automated tests for critical logic and a verified Android build.
6. Be described accurately; planned work must never be labelled complete.
