# ATLAS OSINT Reliability Architecture

Status: architecture decision for production design; not a claim that high availability is deployed.

## Non-negotiable reliability objective

The production system must be designed for high availability and recoverability. A single free-tier instance, sleeping service, expiring free database, or ephemeral filesystem is not an acceptable production dependency. No provider can honestly promise zero downtime; availability targets, recovery objectives, and tested failover are required.

## Operating modes

1. **Development / evaluation:** may use free or low-cost resources, synthetic data, and reduced availability. It must be clearly labelled non-production.
2. **Production:** only after the service has a paid/appropriate availability plan, redundant application instances, durable database, backup/restore verification, monitoring, alerting, and a documented incident process. No production migration is automatic.

## Target architecture

- Android client: native Kotlin/Jetpack Compose, encrypted local database, durable local write queue, explicit sync state, bounded retries with exponential backoff and jitter, idempotency keys, and conflict handling. Core saved evidence and notes remain readable offline.
- API tier: stateless FastAPI instances behind a managed load balancer; at least two instances across failure domains where the provider/plan supports it; health/readiness endpoints; graceful shutdown; request timeouts and rate limits.
- Database: managed PostgreSQL with high availability/failover where available, automated point-in-time recovery, encrypted backups, connection pooling, schema migrations, and periodic restore drills. Do not treat a free expiring database as durable production storage.
- Background work: durable queue and separately scalable workers for collection, enrichment, and monitoring. Jobs must be idempotent and retry-safe.
- Data sources: independent adapters, per-source circuit breakers, rate limits, provenance capture, and graceful degradation when a source is unavailable.
- Observability: centralized structured logs, metrics, traces, uptime checks from more than one region, alert routing, and audit events for sensitive operations.
- Security: TLS, managed secrets, least-privilege service identities, key rotation, encrypted storage/backups, dependency scanning, and an auditable admin path.

## Initial service objectives to agree and test

These are proposed engineering targets, not existing guarantees:
- API monthly availability target: 99.9% after production deployment.
- Recovery time objective (RTO): 60 minutes or less for a regional/service failure.
- Recovery point objective (RPO): 15 minutes or less for primary operational data.
- Backup restore: quarterly restore exercise, with recorded duration and integrity checks.
- Client: saved records and drafts remain usable without network; sync resumes safely after reconnect.

## Release gates

A production release is blocked until all are true:
- At least two healthy API instances and a tested failover path.
- Database HA and automated backups are configured; a restore drill succeeds.
- No critical or high severity security findings remain unresolved.
- Health/readiness, metrics, logs, and alerts are verified.
- Load, restart, dependency-outage, and network-loss tests pass.
- Android offline queue, duplicate submission protection, and conflict behavior pass tests.
- Rollback and incident runbooks exist.
- Actual recurring cost, quotas, data location, and provider limitations are reviewed and explicitly approved.

## Render decision

Render Free is permitted only for a non-production development environment. Free services can sleep/restart and free database resources have lifecycle/storage limitations; therefore they are not selected as the production reliability foundation. A paid or otherwise appropriately redundant provider configuration must be reviewed before production deployment.

## Current implementation gap

The repository currently contains an Android navigation shell and a FastAPI/PostgreSQL scaffold. It does not yet implement the architecture above, and no production service or database is deployed. The first implementation milestone is a local-first Android data layer plus API reliability primitives and automated tests, followed by provider-specific deployment design and failure testing.
