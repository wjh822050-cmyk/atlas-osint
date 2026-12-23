# ATLAS OSINT platform architecture

## Product objective

Build a personal, extensible platform for discovering, collecting, preserving, searching, investigating, and monitoring as much lawfully accessible public information as practical. Do not claim complete internet coverage. Show collection coverage, freshness, failures, and access gaps honestly.

## One shared information pipeline

1. Discover candidate public sources.
2. Register and assess source type, languages, access method, and access status.
3. Collect through replaceable source connectors.
4. Normalize content and metadata while preserving original payloads.
5. Deduplicate without destroying source provenance.
6. Store records, media references, timestamps, hashes, and collection history.
7. Index for full-text and time-based retrieval.
8. Link entities, places, organizations, and events.
9. Corroborate claims across independent sources and retain contradictions.
10. Run user-directed investigations and continuous monitoring through the same pipeline.

## Capability layers above the Android shell

- Global discovery: source discovery and source registry.
- Collection: connector adapters for APIs, RSS/Atom, public web pages, public datasets, public files, and public platform endpoints.
- Processing: parsing, language detection, translation adapters, normalization, deduplication, and media metadata extraction.
- Evidence store: original payload references, normalized records, provenance, hashes, and version history.
- Intelligence: entity resolution, event linking, cross-source corroboration, timelines, and uncertainty tracking.
- Operations: scheduling, retries with backoff, health checks, rate limits, quotas, and visible failure reporting.
- User experience: chronological global timeline, search, target investigations, monitoring, and exportable evidence reports.

## Architectural rules

- Every connector implements the shared PublicSourceConnector contract.
- A source is not connected merely because it was discovered; successful collection must be verified.
- Preserve original source URL, publication time, collection time, language, and provenance.
- Never silently discard an item because it is not currently relevant to an investigation.
- Keep source discovery separate from permission to collect. Respect public access conditions, robots policies, platform terms, rate limits, authentication boundaries, and privacy law. Do not bypass paywalls, logins, CAPTCHAs, or technical access controls.
- Keep connectors replaceable; adding a source type must not require rewriting storage or the timeline.
- Make automation observable: every run records start/end, status, item counts, cursor, warnings, and failure reason.
- Prefer deterministic, testable processing. AI is optional and must not be a prerequisite for collection or storage.

## Delivery sequence

1. Shared source, record, and connector contracts.
2. Persistent source registry and collection-run ledger (this change).
3. Durable original and normalized record storage with provenance.
4. First reusable connector plus connector conformance tests.
5. Scheduled collection, retries, and health reporting.
6. Search and chronological timeline.
7. Source discovery expansion and multi-language processing.
8. Entity/event linking, corroboration, investigations, and monitoring.

## Current implementation boundary

This change adds a local SQLite registry and collection-run ledger. It does not yet collect network content, persist full article/document payloads, schedule background work, or claim global source coverage. The next stage is durable record storage, then a verified connector and scheduler.
