# ATLAS OSINT — Unified Data Architecture

Status: canonical contract for Stage 2, item 1. Section 5 records the baseline observed before implementation; Section 8 records the current implementation state.

## 1. Design principles

- **Local-first:** the Android evidence library remains usable without the backend or network.
- **Stable cross-store identity:** domain records use UUIDs as their public identifiers. A local SQLite integer row key may remain as an implementation detail, but must never be used as a sync identity.
- **One meaning per field:** timestamps and provenance fields must not be overloaded.
- **Explicit adapters:** Android SQLite storage, API JSON, and backend SQLAlchemy models may use different physical representations, but must map to this contract.
- **Safe evolution:** schema changes require versioned migrations. Existing user records must be preserved; no destructive table recreation.
- **Traceability:** preserve the original source URL and distinguish source publication time from collection and local creation time.

## 2. Canonical core records

### 2.1 Evidence

| Field | Type / constraint | Meaning |
|---|---|---|
| `id` | UUID, required, immutable | Stable identity across local storage and any future sync |
| `title` | string, 1–500 chars, required | Human-readable evidence title |
| `url` | HTTP(S) URL, max 2048 chars, required | Original public source URL |
| `source_name` | string, max 200 chars, nullable | Publisher/provider name when known |
| `source_type` | string enum, required; default `web` | `web`, `news`, `government`, `company`, `academic`, `international_organization`, `legal`, or `other` |
| `published_at` | UTC timestamp, nullable | Publication time stated by the original source |
| `collected_at` | UTC timestamp, nullable | Time the app/provider retrieved the source; null for a manually saved link when no collection occurred |
| `created_at` | UTC timestamp, required | Time the evidence record was first created in the user's workspace |
| `excerpt` | string, max 10000 chars, nullable | Optional captured excerpt; not a substitute for the original source |
| `content_hash` | SHA-256 hex string (64 chars), nullable | Hash of a precisely defined captured content representation, when one exists |

The three time fields are deliberately distinct:
- `published_at` describes the source.
- `collected_at` describes retrieval.
- `created_at` describes creation of the user's record.

A manually saved URL must not have its save time copied into `published_at` or `collected_at`.

### 2.2 Entity

| Field | Type / constraint | Meaning |
|---|---|---|
| `id` | UUID, required, immutable | Stable entity identity |
| `name` | string, 1–300 chars, required | Display name |
| `entity_type` | string enum, 1–40 chars, required | Initially `person`, `company`, `organization`, `place`, `event`, or `other` |
| `canonical_key` | string, 1–400 chars, required, unique | Normalized identity key used for deduplication; not merely the display name |
| `description` | string, max 10000 chars, nullable | Optional descriptive context |
| `created_at` | UTC timestamp, required | Record creation time |

Entity names alone are not proof that two references describe the same real-world entity. Entity resolution must retain uncertainty and supporting evidence when implemented.

### 2.3 EntityMention

| Field | Type / constraint | Meaning |
|---|---|---|
| `id` | UUID, required, immutable | Stable mention identity |
| `evidence_id` | UUID, required, foreign key to Evidence | Evidence in which the entity is mentioned |
| `entity_id` | UUID, required, foreign key to Entity | Referenced entity |
| `context` | string, nullable | Relevant surrounding context |

The pair (`evidence_id`, `entity_id`) is unique for the initial simple mention model. If later work requires multiple distinct mentions of the same entity in one evidence item, this constraint must be deliberately replaced with occurrence-level identifiers and offsets.

## 3. Identifier and timestamp representation

### Cross-store identifiers
- Canonical IDs are UUID strings in API/JSON representations.
- The backend stores them as UUID values.
- Android SQLite may retain an integer primary key for efficient local row access, but must add and persist a unique UUID field for the canonical `id`.
- UUIDs are generated when a local record is created, so a future sync can preserve identity rather than asking the server to invent a different ID.
- Future create/sync endpoints must accept an existing canonical UUID and be idempotent for repeated submissions.

### Timestamps
- API/JSON timestamps use ISO 8601 / RFC 3339 UTC, for example `2026-12-06T12:30:00Z`.
- Android SQLite may store timestamps as integer Unix epoch milliseconds internally; adapters convert to/from UTC strings.
- Naive local timestamps must not be sent over the API.
- Do not infer publication or collection time from local record creation time.

## 4. Validation and normalization

- Trim required human-readable text before validation.
- Reject blank required strings.
- Enforce the field length limits in this document at both client and API boundaries.
- Accept only HTTP and HTTPS source URLs, with a non-empty host and a maximum length of 2048 characters.
- Normalize an empty optional text field to null.
- Validate `content_hash` as exactly 64 hexadecimal characters; store lowercase.
- Use explicit source/entity type values; unknown values should be rejected or mapped to `other` by a documented compatibility rule, never silently reinterpreted.
- Preserve the original URL after safe trimming; do not rewrite query strings or remove tracking parameters as part of identity normalization.

## 5. Baseline mapping observed before Stage 2 implementation

| Canonical field | Android SQLite today | Backend today | Required alignment |
|---|---|---|---|
| Evidence `id` | `INTEGER AUTOINCREMENT` | UUID primary key | Add a persistent UUID to SQLite; keep integer key internal only |
| `title`, `url` | Present | Present | Keep existing 500 / 2048 limits and HTTP(S) validation |
| `source_name` | Missing | Required string | Make nullable for manually saved links or collect a truthful value; do not invent a publisher |
| `source_type` | Missing | String default `web` | Add with the documented default and validation |
| `published_at` | Missing | Nullable timezone-aware datetime | Add nullable field |
| `collected_at` | Missing | Required timezone-aware datetime | Make nullable for manual saves; populate only when retrieval occurred |
| `created_at` | Currently represented by `saved_at` milliseconds | Backend UTC datetime | Map old `saved_at` to `created_at` during migration |
| `excerpt`, `content_hash` | Missing | Present | Add nullable fields and matching validation |
| Entity / EntityMention | Not present locally | Present | Add local tables and UUID foreign-key relationships in a later migration |

This table is the initial inspection snapshot, not the current implementation status. See Section 8 for the changes made against this contract.

## 6. Safe migration plan

The first Android migration must preserve every existing `evidence` row:
1. Keep the existing integer primary key and all existing title/URL values.
2. Add the canonical UUID field and generate one UUID per existing row.
3. Add the new optional provenance/content fields without fabricating values.
4. Copy the existing `saved_at` value to canonical `created_at`; retain `saved_at` temporarily for backward compatibility until all readers use the adapter.
5. Assign `source_type = web` to legacy manually saved URLs; leave `source_name`, `published_at`, `collected_at`, `excerpt`, and `content_hash` null unless real values exist.
6. Add uniqueness/index constraints only after backfilling and verifying the IDs.
7. Test migration from a populated version-1 database, reopen/persistence, and failure rollback before release.

The backend alignment must separately:
- allow client-supplied UUIDs on create while retaining server-generated UUIDs when omitted;
- make `source_name` nullable for manual links;
- make `collected_at` nullable when no retrieval event exists;
- validate source/entity type values consistently;
- test UTC serialization and round-trip behavior.

No sync endpoint or network dependency is introduced by this contract.

## 7. Implementation order and acceptance criteria

1. Approve/use this canonical field contract as the source of truth.
2. Implement Android schema migration and model/serialization adapter, preserving old rows.
3. Align backend schemas/models and API serialization with the same contract.
4. Add contract tests for field validation, UUID stability, timestamp semantics, and legacy migration.
5. Run Android unit tests + debug APK build and backend tests on the exact same latest commit.
6. Only mark Stage 2 item 1 complete when both sides and their tests pass. Until then this is an architecture baseline, not a completed feature.


## 8. Implementation status

The following implementation work has been committed on branch `native-android`:

### Android SQLite schema version 2
- Added a persistent UUID field (`record_id`) for cross-store identity while retaining the integer primary key as an internal local row key.
- Added `source_name`, `source_type`, `published_at`, `collected_at`, `created_at`, `excerpt`, and `content_hash`.
- Version-1 migration backfills one UUID per existing evidence row and copies legacy `saved_at` into `created_at`.
- Legacy source name, publication/collection time, excerpt, and hash remain null unless genuine values exist; legacy `source_type` defaults to `web`.
- Added tests for populated version-1 migration, identifier persistence after reopening, optional metadata, and boundary validation.

### Backend model and API alignment
- Evidence and entity create schemas accept a client-generated UUID; the server still generates one when omitted.
- Evidence `source_name` and `collected_at` are optional for manually saved links.
- Evidence URL, source type, entity type, UTC timestamp, excerpt, and content hash validation now follow the canonical contract.
- API tests cover client-provided IDs, manual-link semantics, UTC handling, and invalid metadata.

### Remaining limitations
- The Android entity and entity-mention tables are not implemented yet.
- No Android-to-backend sync endpoint or network integration is implemented.
- The backend uses SQLAlchemy model metadata but does not yet include a versioned database migration for an already-created persistent backend database. In particular, an older database may still enforce NOT NULL on `source_name` or `collected_at`; do not deploy the newly optional API fields against such a database until a proper database migration is added and tested.
- Backend CI passed on commit `c86aa9bd17c93fc9bf7361cc246f096608a6d77a`. Android unit tests and APK build for that exact commit must also pass before this architecture item can be accepted.

This remains an implementation in progress. A written contract, schema changes, or one green workflow alone do not constitute completion of Stage 2 item 1.
