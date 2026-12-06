# ATLAS OSINT API

Private backend foundation for the ATLAS OSINT Android client.

## Included in this milestone

- FastAPI service with a public liveness endpoint at `GET /health`
- API-key protected evidence and entity endpoints
- PostgreSQL data model for evidence, entities, and evidence/entity mentions
- Docker Compose development environment
- Basic authentication dependency tests

## Run locally with Docker

1. Copy `.env.example` to `.env`.
2. Replace `API_KEY` and the PostgreSQL password with long random secrets.
3. From the repository root run:

```sh
docker compose up --build
```

API docs: `http://localhost:8000/docs`

## API

All `/v1/*` endpoints require the `X-API-Key` header.

- `GET /health` — liveness only; does not expose secrets or database contents
- `GET /v1/evidence?limit=50&offset=0`
- `POST /v1/evidence`
- `GET /v1/entities?limit=50`
- `POST /v1/entities`

Example evidence payload:

```json
{
  "title": "Example public report",
  "url": "https://example.org/report",
  "source_name": "Example publisher",
  "source_type": "report",
  "excerpt": "Short excerpt with provenance retained."
}
```

## Security boundary

This is an initial single-operator API-key deployment scaffold, not a finished production identity system. Do not expose it directly to the public internet until TLS, secret management, rate limiting, backup/restore, database migrations, and per-user authorization are implemented. Only ingest information that is lawfully public or otherwise authorized. Keep source URLs and collection timestamps attached to evidence; distinguish source facts from analyst interpretation.

Schema auto-creation is enabled only for local Compose development. Production deployments should use versioned migrations before disabling `AUTO_CREATE_SCHEMA`.
