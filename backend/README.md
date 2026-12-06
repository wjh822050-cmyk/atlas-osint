# ATLAS OSINT API

Private backend foundation for the ATLAS OSINT Android client.

## Included infrastructure

- FastAPI liveness and database-readiness endpoints.
- API-key protected evidence and entity endpoints.
- SQLAlchemy models for evidence, entities, and evidence/entity mentions.
- Alembic versioned schema migrations, including safe adoption of existing databases and nullable metadata fields.
- Structured request logs with per-request correlation IDs. Request bodies, query strings, API keys, and evidence text are not logged.
- Docker Compose development environment with database health checks.

## Run locally with Docker

1. Copy `.env.example` to `.env`.
2. Replace `API_KEY` and `POSTGRES_PASSWORD` with long random secrets.
3. From the repository root run:

```sh
docker compose up --build
```

The API container runs `alembic upgrade head` before starting Uvicorn. Existing database records are retained; the adoption baseline creates only missing tables, and the next migration relaxes the publisher/collection metadata constraints without fabricating values.

API docs: `http://localhost:8000/docs`

## Database migrations

From the `backend` directory:

```sh
alembic upgrade head
alembic current
```

Do not turn on `AUTO_CREATE_SCHEMA` outside local development/test. Existing production-like databases must be upgraded through Alembic before the app uses the relaxed evidence fields. Back up the database before applying migrations.

## Health and API

- `GET /health` — process liveness only.
- `GET /health/ready` — checks database connectivity.
- All `/v1/*` endpoints require the `X-API-Key` header.
- `GET /v1/evidence?limit=50&offset=0`
- `POST /v1/evidence`
- `GET /v1/entities?limit=50`
- `POST /v1/entities`

## PostgreSQL backup and restore

Run from the repository root while the Compose database is healthy:

```sh
./backend/scripts/backup-postgres.sh
```

The script writes a custom-format PostgreSQL dump and a SHA-256 checksum under `backups/`, with restrictive local file permissions. Keep a copy away from the machine that runs the database.

Restore is deliberately gated because it changes the target database:

```sh
CONFIRM_RESTORE=YES ./backend/scripts/restore-postgres.sh ./backups/atlas-postgres-YYYYMMDDTHHMMSSZ.dump
```

The checksum sidecar must be present and valid. The restore archive is checked before import and `pg_restore` uses a single transaction. Make a separate backup before every restore. These scripts require Docker Compose and a running Compose PostgreSQL service; they are not a hosted backup service and have not been tested against a live production deployment.

## Reliability boundary

SQLAlchemy uses pre-ping and a finite connection recycle interval. The Android app monitors validated network availability and has a bounded retry policy for transient I/O errors; no remote sync or public-source API client is wired yet. The local Android evidence store remains independent of backend availability.

This remains a personal foundation, not a production-ready public internet service. Before exposure, add TLS termination, a proper single-user identity/authorization design, rate limiting, managed secrets, network security review, and scheduled off-device backup retention. No uptime guarantee is claimed.
