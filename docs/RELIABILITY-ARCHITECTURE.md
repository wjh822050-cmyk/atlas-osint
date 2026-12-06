# ATLAS OSINT — Personal Edition Reliability and Security

This document describes a proportionate reliability design for one person's OSINT workspace. It is not a claim that production infrastructure is deployed.

## Guiding decision

Keep the Android app local-first. Saved evidence and notes should remain readable and manageable without an internet connection. Add remote services only when they provide clear personal value, such as private multi-device sync or scheduled monitoring.

## Required baseline

### Android client
- Native Kotlin/Jetpack Compose.
- Encrypted local database for saved evidence and notes.
- Android Keystore-backed protection for encryption keys.
- Explicit, tested schema migrations.
- Export/backup and restore verification.
- Network timeouts, bounded retries, and clear offline/error states.
- No secrets embedded in the APK.

### Optional personal backend
- A small, maintainable API and database are sufficient initially.
- Use HTTPS, managed secrets, authentication, and authorization for every private record.
- Use database migrations rather than automatic production schema creation.
- Apply rate limits, request validation, timeouts, and structured error handling.
- Back up user data and periodically test restoration.
- Keep core local evidence access independent of backend availability.

### Public-source integrations
- Prefer official APIs, RSS feeds, and documented open-data services.
- Respect provider terms, rate limits, robots policies, and licensing.
- Isolate providers so one outage does not break all search.
- Record provider, source URL, collection time, publication time when known, and retrieval status.
- Clearly label partial results and stale data.

## Not required for the personal edition at the outset

- Multi-region application clusters.
- Managed load balancers and multiple API replicas.
- Distributed queues and worker fleets.
- Complex tracing platforms or enterprise SIEM.
- 99.9% uptime commitments or institutional recovery objectives.
- Paid cloud hosting for features that can operate locally.

These may be reconsidered only if actual usage, sync needs, or monitoring frequency justify their cost and operational burden.

## Deployment and cost policy

- Default to zero recurring cost and local operation.
- Free hosting may be used for experiments only after documenting sleep, quota, data-retention, and reliability limitations.
- Do not place irreplaceable evidence solely on an ephemeral or expiring free service.
- Do not create paid services or subscriptions without explicit user approval.
- No provider can honestly guarantee zero downtime; design the client to degrade gracefully.

## Current gaps

The local SQLite store is currently unencrypted. The backend uses a simple API-key scaffold and is not ready for public internet deployment. Backups, restore drills, authentication suitable for remote personal use, and real sync are not implemented.
