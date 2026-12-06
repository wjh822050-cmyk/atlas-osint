# ATLAS OSINT — Stage 2 Core Infrastructure

This document describes the implemented personal-scale infrastructure foundation. It is not a claim that remote sync or production deployment is live.

## 1. Canonical data contract

See [UNIFIED-DATA-ARCHITECTURE.md](UNIFIED-DATA-ARCHITECTURE.md). Evidence, Entity, and EntityMention use persistent UUID identifiers across local and backend stores. Source publication, collection, and workspace creation times have separate meanings.

## 2. Local database management

- Android SQLite is process-scoped and offline-first.
- Schema versions 1 to 3 migrate without dropping existing evidence.
- Evidence supports local create, update, delete, latest-list and text/source-type filtering operations.
- Entities and evidence-entity mentions are stored locally with unique keys, foreign keys, indexes, and cascade deletion.
- Writes and backup restore use SQLite transactions; foreign-key enforcement is enabled.

## 3. Backup and restore

- The Android evidence screen exposes JSON export and restore through Android's document picker.
- A backup includes evidence, entities, and mention relationships.
- A SHA-256 checksum protects the payload against accidental corruption.
- Restore validates the full file and relationships before replacing data in one SQLite transaction.
- Backups are currently **not encrypted**. Keep exported files in a trusted location; encryption/key management is scheduled for Stage 8.
- Operator-run PostgreSQL custom-format dump and restore scripts live under `backend/scripts/`; restores require an explicit confirmation flag and SHA-256 sidecar verification.

## 4. Logs and exception monitoring

- Android writes rotating local logs and records uncaught exceptions without transmitting telemetry.
- The backend emits structured JSON request logs and request IDs.
- The backend logs request method, path, status, duration, and exception class only; it does not log request bodies, URL query strings, API keys, or evidence content.
- Backend exposes liveness and database-readiness checks.

## 5. Network recovery

- Android monitors whether the active network has validated internet access and exposes the state to the UI.
- A bounded exponential-backoff policy retries transient I/O failures and never retries cancellation, TLS certificate errors, or HTTP error responses.
- Android now has a small HTTP client wired to the backend /health/ready check. It applies the configured connect/read timeouts and retry count. No evidence synchronization or public-source collection calls are wired yet.

## 6. Configuration

- Android stores an optional API base URL, timeouts, and retry count in SharedPreferences.
- Base URL validation rejects malformed schemes and embedded credentials.
- No API key or secret is stored in this configuration.
- Backend settings are validated through Pydantic Settings and environment variables.

## 7. Modularity

Android application code now separates core configuration, networking, logging, backup/data access, and UI concerns into explicit packages. The backend separates settings, database/session management, request handling, logging, models, schemas, and versioned migrations.

## 8. Backend schema migration

Alembic has an adoption baseline that creates only missing tables and a follow-on migration that makes `source_name` and `collected_at` nullable for manually saved evidence. The migration test starts from an older SQLite schema, retains an existing evidence/entity/mention graph, and verifies foreign keys after the table rebuild.

## 9. Remaining boundaries

- No Android-to-backend synchronization or multi-device conflict resolution.
- No live source collection/search transport.
- No encrypted local database or encrypted backup.
- No remote crash-reporting service; exception records remain local.
- The backend still uses a simple API-key scaffold and must not be exposed publicly without later security-stage work.
- Do not interpret a validated network connection as proof that a remote API is reachable.
