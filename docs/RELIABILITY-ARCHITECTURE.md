# ATLAS OSINT — Personal Edition Reliability and Security

This document describes a proportionate reliability design for one person's OSINT workspace. It is not a claim that production infrastructure is deployed.

## Guiding decision

Keep the Android app local-first. Saved evidence and notes remain available without the backend or network. Remote services are optional and should be introduced only when they provide clear personal value.

## Android client

- Native Kotlin/Jetpack Compose, with process-scoped database ownership.
- Versioned SQLite migrations that preserve legacy records.
- Foreign-key enforcement for local evidence/entity relationships.
- Local evidence create/update/delete/search data operations.
- JSON backup and restore through Android's document picker. The format is versioned, bounded, checksummed, validated before restore, and restored in a single SQLite transaction.
- Rotating local logs and uncaught-exception recording; no telemetry is transmitted.
- Validated connectivity status and a bounded exponential retry policy connected to the backend readiness health check. This does not yet provide evidence sync or public-source collection.
- Centralized non-secret runtime configuration. API credentials are not stored in preferences or embedded in the APK.

## Optional personal backend

- FastAPI with SQLAlchemy and PostgreSQL.
- Versioned Alembic migrations, including a non-destructive adoption baseline and tested nullable publisher/collection metadata migration.
- Structured request logging and correlation IDs. Request bodies, query strings, API keys, and evidence content are excluded from request logs.
- Separate liveness and database-readiness checks.
- PostgreSQL custom-format backup and restore scripts for the user's own Docker Compose deployment. Restore requires explicit confirmation, checksum validation, archive validation, and a single transaction.
- Keep the local evidence store independent of backend availability.

The backend still has a basic API-key authentication scaffold. It is not ready to be exposed as a public service.

## Deployment and cost policy

- Prefer free, local, and open-source components.
- Do not create paid services or subscriptions without explicit approval.
- Do not place irreplaceable data solely on an ephemeral or expiring free service.
- Store database backups off-device and test restore procedures; a local dump on the same machine is not disaster recovery.
- No service can honestly guarantee zero downtime. Design clients to degrade gracefully.

## Remaining gaps

- Android local database and exported JSON backups are not encrypted; local encryption, key management, and encrypted backup are scheduled for Stage 8.
- No Android-to-backend evidence synchronization, multi-device conflict resolution, or public-source API client exists yet. The live HTTP client currently checks backend readiness only.
- The backend uses a shared API-key scaffold rather than a complete user identity and per-record authorization system.
- PostgreSQL backup scripts are operator-run and require a running Compose deployment; no unattended schedule, off-device retention, or hosted recovery service is configured.
- No remote crash-reporting service is used; exception records remain local.
- These foundations have not yet been subjected to long-duration, weak-network, or large-dataset acceptance tests scheduled for Stage 10.
