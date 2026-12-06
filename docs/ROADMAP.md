# ATLAS OSINT — Engineering Roadmap

This roadmap distinguishes planned work from verified implementation. A milestone is complete only after code review and reproducible tests.

## Milestone 0 — Repository and source baseline

- [x] Create private GitHub repository.
- [x] Establish project scope and security principles.
- [ ] Import the existing Android/Floot application source.
- [ ] Record framework versions, build commands, environment variables, and release procedure.
- [ ] Identify secrets and remove them from source history before any wider sharing.

## Milestone 1 — Make the existing application safe and reproducible

- [ ] Run type checks and tests across the complete imported project.
- [ ] Verify sign-in and account-scoped authorization.
- [ ] Replace destructive delete-all synchronization with safe, conflict-aware upsert/merge semantics.
- [ ] Test that one account cannot read or modify another account's records.
- [ ] Document database migrations and backup/restore.

## Milestone 2 — Public-source ingestion

Planned source adapters:
- News: GDELT, with a Google News RSS fallback where appropriate.
- Scholarly metadata: OpenAlex and Crossref.
- Company disclosures: SEC EDGAR public filing search.

Engineering requirements:
- [ ] Wire the unified search endpoint into the mobile UI.
- [ ] Validate query inputs and enforce provider-specific limits.
- [ ] Record provider status, collection time, canonical URL, and raw metadata.
- [ ] Handle timeouts, rate limits, partial provider failures, and retries.
- [ ] Add integration tests with deterministic fixtures; avoid depending on live provider responses for unit tests.

## Milestone 3 — Evidence repository

- [ ] Verify evidence create/list endpoints and fix request/schema mismatches.
- [ ] Coerce and validate pagination query parameters.
- [ ] Apply identical filters to result and count queries.
- [ ] Preserve source provenance and content hashes.
- [ ] Support review states: unreviewed, corroborated, disputed, rejected.
- [ ] Keep analyst confidence distinct from source reliability and verification status.

## Milestone 4 — Entity, relationship, and event analysis

- [ ] Entity normalization and alias management.
- [ ] Evidence-backed entity mentions.
- [ ] Candidate relationships with explicit review state.
- [ ] Event timeline and location references.
- [ ] Prevent unsupported inferences from being represented as established facts.

## Milestone 5 — Monitoring and reporting

- [ ] User-owned watch targets and scheduled checks.
- [ ] Change detection with source snapshots or hashes.
- [ ] Alert deduplication and delivery preferences.
- [ ] Reports with citations, collection dates, uncertainty, and limitations.
- [ ] Export data in documented, portable formats.

## Milestone 6 — Android release pipeline

- [ ] Confirm the actual mobile framework and supported Android build path.
- [ ] Configure CI checks and build artifacts.
- [ ] Configure signing through protected secrets, never repository files.
- [ ] Test installation, upgrade, offline/error states, and data migration on Android.
- [ ] Publish versioned APK releases with checksums and release notes.

## Definition of done

A feature is not complete because a screen exists. It must have:
1. A working implementation connected to real data or a clearly labelled fixture.
2. Authorization and privacy checks where relevant.
3. Error, empty, and partial-failure handling.
4. Tests and documented limitations.
5. A verified Android user flow where the feature is mobile-facing.
