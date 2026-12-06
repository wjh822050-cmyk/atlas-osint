import pytest
from datetime import datetime, timezone
from uuid import UUID

from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app import models, security
from app.database import Base, get_db
from app.main import app


@pytest.fixture
def client(monkeypatch):
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    TestingSessionLocal = sessionmaker(bind=engine, autoflush=False, autocommit=False)
    Base.metadata.create_all(bind=engine)

    def override_get_db():
        db = TestingSessionLocal()
        try:
            yield db
        finally:
            db.close()

    app.dependency_overrides[get_db] = override_get_db
    monkeypatch.setattr(security.settings, "app_env", "development")
    monkeypatch.setattr(security.settings, "api_key", "test-api-key")

    with TestClient(app) as test_client:
        yield test_client

    app.dependency_overrides.clear()
    Base.metadata.drop_all(bind=engine)
    engine.dispose()


def test_health_is_public(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"


def test_api_rejects_missing_key(client):
    response = client.get("/v1/entities")
    assert response.status_code == 401


def test_entity_create_and_list(client):
    created = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json={
            "name": "Example Organization",
            "entity_type": "organization",
            "canonical_key": "example-organization",
            "description": "Test record",
        },
    )
    assert created.status_code == 201
    assert created.json()["canonical_key"] == "example-organization"

    listed = client.get("/v1/entities", headers={"X-API-Key": "test-api-key"})
    assert listed.status_code == 200
    assert len(listed.json()) == 1


def test_entity_create_trims_text_and_normalizes_blank_description(client):
    response = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json={
            "name": "  Example Organization  ",
            "entity_type": " organization ",
            "canonical_key": " example-organization ",
            "description": "   ",
        },
    )

    assert response.status_code == 201
    assert response.json()["name"] == "Example Organization"
    assert response.json()["entity_type"] == "organization"
    assert response.json()["canonical_key"] == "example-organization"
    assert response.json()["description"] is None


@pytest.mark.parametrize("field", ["name", "entity_type", "canonical_key"])
def test_entity_rejects_whitespace_only_required_fields(client, field):
    payload = {
        "name": "Example Organization",
        "entity_type": "organization",
        "canonical_key": "example-organization",
    }
    payload[field] = "   "

    response = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json=payload,
    )

    assert response.status_code == 422


def test_entity_description_length_is_bounded(client):
    response = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json={
            "name": "Example Organization",
            "entity_type": "organization",
            "canonical_key": "example-organization",
            "description": "x" * 10001,
        },
    )

    assert response.status_code == 422


def test_evidence_create_trims_text_and_normalizes_blank_excerpt(client):
    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json={
            "title": "  Public report  ",
            "url": "https://example.org/report",
            "source_name": "  Example Source  ",
            "source_type": " web ",
            "excerpt": "   ",
        },
    )

    assert response.status_code == 201
    assert response.json()["title"] == "Public report"
    assert response.json()["source_name"] == "Example Source"
    assert response.json()["source_type"] == "web"
    assert response.json()["excerpt"] is None


@pytest.mark.parametrize("field", ["title", "source_name", "source_type"])
def test_evidence_rejects_whitespace_only_required_fields(client, field):
    payload = {
        "title": "Public report",
        "url": "https://example.org/report",
        "source_name": "Example Source",
        "source_type": "web",
    }
    payload[field] = "   "

    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json=payload,
    )

    assert response.status_code == 422


def test_evidence_url_length_is_bounded(client):
    prefix = "https://example.org/"
    long_url = prefix + "x" * (2049 - len(prefix))
    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json={
            "title": "Public report",
            "url": long_url,
            "source_name": "Example Source",
        },
    )

    assert response.status_code == 422


def test_evidence_list_uses_id_as_stable_tiebreaker_for_matching_timestamps(client):
    dependency = app.dependency_overrides[get_db]()
    db = next(dependency)
    timestamp = datetime(2026, 1, 1, tzinfo=timezone.utc)
    lower_id = UUID("00000000-0000-0000-0000-000000000001")
    higher_id = UUID("00000000-0000-0000-0000-000000000002")
    try:
        db.add_all(
            [
                models.Evidence(
                    id=lower_id,
                    title="Earlier ID",
                    url="https://example.org/1",
                    source_name="Example",
                    collected_at=timestamp,
                ),
                models.Evidence(
                    id=higher_id,
                    title="Later ID",
                    url="https://example.org/2",
                    source_name="Example",
                    collected_at=timestamp,
                ),
            ]
        )
        db.commit()
    finally:
        dependency.close()

    response = client.get(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
    )

    assert response.status_code == 200
    assert [item["id"] for item in response.json()["items"]] == [
        str(higher_id),
        str(lower_id),
    ]


def test_invalid_pagination_returns_422(client):
    headers = {"X-API-Key": "test-api-key"}
    invalid_entity_limit = client.get("/v1/entities?limit=0", headers=headers)
    invalid_evidence_limit = client.get("/v1/evidence?limit=101", headers=headers)
    invalid_evidence_offset = client.get("/v1/evidence?offset=-1", headers=headers)

    assert invalid_entity_limit.status_code == 422
    assert invalid_evidence_limit.status_code == 422
    assert invalid_evidence_offset.status_code == 422


def test_duplicate_entity_key_returns_conflict_and_session_recovers(client):
    headers = {"X-API-Key": "test-api-key"}
    payload = {
        "name": "Example Organization",
        "entity_type": "organization",
        "canonical_key": "same-key",
    }
    assert client.post("/v1/entities", headers=headers, json=payload).status_code == 201

    duplicate = client.post("/v1/entities", headers=headers, json=payload)
    assert duplicate.status_code == 409
    assert duplicate.json()["detail"] == "Resource conflicts with an existing record"

    subsequent = client.post(
        "/v1/entities",
        headers=headers,
        json={
            "name": "Another Organization",
            "entity_type": "organization",
            "canonical_key": "another-key",
        },
    )
    assert subsequent.status_code == 201
