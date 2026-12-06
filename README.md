# ATLAS OSINT — Personal Intelligence Workspace

**A personal adaptation of a professional, global open-source intelligence (OSINT) platform.**

ATLAS is designed to give one person a disciplined workflow for discovering, collecting, verifying, organizing, monitoring, and analyzing lawful public information. It follows professional intelligence-analysis practices without reproducing the scale, staffing, cost, or infrastructure of a national agency.

## Product intent

Build a capable personal intelligence workbench — not merely a bookmark manager and not an oversized institutional platform.

### Core capabilities

1. **Global public-source discovery** — one search workflow across reputable news, academic metadata, company disclosures, government/open-data portals, and other permitted public sources.
2. **Evidence collection and preservation** — save source URL, title, provider, collection time, publication time when available, notes, and integrity metadata; work offline with saved material.
3. **Source assessment and verification** — distinguish source reliability, claim credibility, corroboration, contradiction, and analyst confidence. Preserve links to original sources.
4. **Entity and event dossiers** — organize public information about organizations, companies, public figures, places, and events; connect each assertion to evidence.
5. **Monitoring and alerts** — follow selected topics, entities, and sources; detect new or changed public information without noisy duplicate alerts.
6. **Analysis and reporting** — create timelines, concise assessments, and exportable reports with citations, collection dates, uncertainty, and limitations.
7. **Portability** — local data export/backup and tested restore; optional private sync only when justified.

## Personal-scale design rules

- Prioritize useful workflows over institutional complexity.
- Android-first, native Kotlin/Jetpack Compose client.
- Local-first evidence access; cloud services are optional, not required for basic use.
- Prefer free, lawful, documented public data sources; respect provider terms, rate limits, and access controls.
- Add a backend only where it provides clear value, such as cross-device sync or scheduled monitoring.
- Avoid paid infrastructure, distributed clusters, dedicated queues, and complex graph systems unless actual usage demonstrates a need.
- Never claim zero downtime or production security without evidence and testing.

## Analysis and safety principles

- Use lawful public information and data the user is authorized to access.
- Do not bypass authentication, paywalls, access controls, or private systems.
- Do not facilitate invasive profiling, stalking, or collection of private personal information.
- Separate source material, extracted facts, analyst hypotheses, and conclusions.
- Treat automated extraction and AI summaries as aids, not verification.
- Preserve conflicting evidence and uncertainty; every important conclusion should be traceable to sources.

## Current implementation status

The repository currently contains:
- A native Android application foundation with versioned local SQLite storage for evidence, entities, and entity mentions.
- Local evidence data operations, plus an Android screen for saving, listing, editing, deleting, text search, source-type filtering, exporting, and restoring evidence data.
- A versioned JSON backup format with SHA-256 corruption detection and transactional restore. Backup files and the local database are currently **not encrypted**.
- Local rotating logs, crash recording, connectivity status, an HTTP client with bounded retry for backend health checks, and non-secret runtime configuration.
- A FastAPI/PostgreSQL backend with Alembic migrations, structured request logs, readiness checks, and operator-run PostgreSQL backup/restore scripts.
- GitHub Actions workflows for Android APK builds and backend tests.

The following are **not yet implemented**: real global public-source search, source verification workflows, dedicated entity-management UI, monitoring, report generation, evidence synchronization, and end-to-end sync. The current Android HTTP client only checks backend readiness; it does not collect public sources or upload evidence. A screen, schema, or planned adapter is not considered a completed feature.

## Development

Primary branch: `native-android`.

Build the Android debug APK with:

```bash
gradle --no-daemon :app:assembleDebug
```

Backend development instructions are in [backend/README.md](backend/README.md).

## License

No open-source license has been selected. All rights reserved by default.
