# ATLAS OSINT platform architecture

## Product objective
Build a personal, extensible platform for discovering, collecting, preserving, searching, investigating, and monitoring as much lawfully accessible public information as practical. Do not claim complete internet coverage. Show coverage, freshness, failures, and access gaps honestly.

## Shared information pipeline
1. Discover public sources and register their types, languages, and access methods.
2. Collect through replaceable connectors for APIs, RSS/Atom, public web pages, datasets, files, and public platform endpoints.
3. Preserve source-native payloads when available; normalize content and metadata.
4. Deduplicate content without losing per-source provenance.
5. Index records, media references, timestamps, hashes, and collection history.
6. Link entities, places, organizations, and events; corroborate claims and retain contradictions.
7. Run user-directed investigations and continuous monitoring through the same pipeline.

## Architectural rules
- Discovery does not imply permission to collect. Respect public access conditions, robots policies, platform terms, rate limits, authentication boundaries, and privacy law. Never bypass paywalls, logins, CAPTCHAs, or technical access controls.
- Preserve original URL, publication and collection times, language, raw payload when available, and provenance.
- Never discard records merely because they are not currently relevant to an investigation.
- Keep connectors replaceable; new source types must not require rewriting storage or timeline.
- Every collection run records status, counts, cursor, warnings, and failure reason.
- Deterministic processing is preferred. AI is optional, never a prerequisite for collection or storage.

## Delivery sequence
1. Shared source, record, and connector contracts.
2. Persistent source registry and collection-run ledger.
3. Durable normalized records, raw payload retention, multi-source provenance, and pipeline executor (this change).
4. First verified network connector and connector conformance tests.
5. Scheduled collection, retries, and health reporting.
6. Search and chronological timeline.
7. Broader source discovery and multilingual processing.
8. Entity/event linking, corroboration, investigations, and monitoring.

## Current boundary
This stage adds durable record storage, optional source-native payload retention, content deduplication, provenance, and a connector pipeline executor. It does not yet implement a network connector or scheduler and does not claim global coverage.
