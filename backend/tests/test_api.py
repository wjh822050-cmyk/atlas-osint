import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app import security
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


def test_invalid_pagination_returns_422(client):
    response = client.get(
        "/v1/entities?limit=0",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 422
