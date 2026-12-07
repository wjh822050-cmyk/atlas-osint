import pytest
from datetime import datetime, timezone
from uuid import UUID

from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app import main as api_main, models, security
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
    assert UUID(created.json()["id"])

    listed = client.get("/v1/entities", headers={"X-API-Key": "test-api-key"})
    assert listed.status_code == 200
    assert len(listed.json()) == 1


def test_entity_create_accepts_client_generated_uuid(client):
    entity_id = UUID("3f4bd6d1-1b8c-4c5d-9e7b-8b2fd99e6e10")
    response = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json={
            "id": str(entity_id),
            "name": "Example Company",
            "entity_type": "company",
            "canonical_key": "company:example",
        },
    )
    assert response.status_code == 201
    assert response.json()["id"] == str(entity_id)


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


def test_entity_rejects_unknown_type(client):
    response = client.post(
        "/v1/entities",
        headers={"X-API-Key": "test-api-key"},
        json={
            "name": "Example",
            "entity_type": "unknown-type",
            "canonical_key": "example:unknown",
        },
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


def test_evidence_accepts_client_uuid_and_manual_link_without_collection_metadata(client):
    evidence_id = UUID("8b6d02f1-0f38-41b8-974d-34d2740a8f4a")
    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json={
            "id": str(evidence_id),
            "title": "  Manually saved link ",
            "url": " https://example.org/manual ",
            "source_type": " WEB ",
            "source_name": "   ",
            "published_at": None,
            "collected_at": None,
        },
    )

    assert response.status_code == 201
    payload = response.json()
    assert payload["id"] == str(evidence_id)
    assert payload["title"] == "Manually saved link"
    assert payload["url"] == "https://example.org/manual"
    assert payload["source_name"] is None
    assert payload["source_type"] == "web"
    assert payload["published_at"] is None
    assert payload["collected_at"] is None
    assert payload["created_at"].endswith("Z") or payload["created_at"].endswith("+00:00")


def test_evidence_utc_timestamp_and_content_hash_normalization(client):
    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json={
            "title": "Verified source",
            "url": "https://example.org/source",
            "source_name": "Example",
            "published_at": "2026-12-06T12:30:00Z",
            "collected_at": "2026-12-06T12:40:00+00:00",
            "content_hash": "A" * 64,
        },
    )

    assert response.status_code == 201
    payload = response.json()
    assert payload["published_at"].endswith("Z") or payload["published_at"].endswith("+00:00")
    assert payload["collected_at"].endswith("Z") or payload["collected_at"].endswith("+00:00")
    assert payload["content_hash"] == "a" * 64


def test_evidence_rejects_non_utc_timestamp_and_unknown_source_type(client):
    headers = {"X-API-Key": "test-api-key"}
    non_utc = client.post(
        "/v1/evidence",
        headers=headers,
        json={
            "title": "Report",
            "url": "https://example.org/report",
            "published_at": "2026-12-06T13:30:00+01:00",
        },
    )
    unknown_source = client.post(
        "/v1/evidence",
        headers=headers,
        json={
            "title": "Report",
            "url": "https://example.org/report",
            "source_type": "unknown",
        },
    )
    assert non_utc.status_code == 422
    assert unknown_source.status_code == 422


def test_evidence_url_length_is_bounded(client):
    prefix = "https://example.org/"
    long_url = prefix + "x" * (2049 - len(prefix))
    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": "test-api-key"},
        json={
            "title": "Public report",
            "source_name": "Example Source",
            "url": long_url,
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



def test_database_readiness_endpoint_is_separate_from_liveness(client):
    response = client.get("/health/ready")

    assert response.status_code == 200
    assert response.json() == {"status": "ready", "database": "available"}


def test_http_responses_include_request_correlation_id(client):
    response = client.get("/health")

    assert response.status_code == 200
    assert response.headers.get("X-Request-ID")
    assert len(response.headers["X-Request-ID"]) == 36



def test_request_logs_do_not_include_sensitive_payload_or_api_key(client, caplog):
    caplog.set_level("INFO")
    private_title = "private-evidence-title-not-for-logs"
    private_url = "https://example.org/private-investigation-path"
    secret_key = "test-api-key"

    response = client.post(
        "/v1/evidence",
        headers={"X-API-Key": secret_key},
        json={
            "title": private_title,
            "url": private_url,
            "source_name": "Example Publisher",
            "excerpt": "private excerpt text",
        },
    )

    assert response.status_code == 201
    assert secret_key not in caplog.text
    assert private_title not in caplog.text
    assert private_url not in caplog.text
    assert "private excerpt text" not in caplog.text


def test_source_registry_requires_api_key(client):
    response = client.get("/v1/sources")
    assert response.status_code == 401


def test_source_registry_lists_curated_sources(client):
    response = client.get("/v1/sources", headers={"X-API-Key": "test-api-key"})
    assert response.status_code == 200
    sources = response.json()
    assert {source["id"] for source in sources} == {
        "bbc_news_world_rss", "deutsche_welle_rss", "al_jazeera_english_rss", "euronews_english_rss", "openalex", "crossref", "sec_edgar", "data_gov", "eu_data", "uk_data"
    }
    implemented_sources = [
        source for source in sources
        if source["id"] in {"bbc_news_world_rss", "deutsche_welle_rss", "al_jazeera_english_rss", "euronews_english_rss", "data_gov", "eu_data", "uk_data"}
    ]
    catalogue_only_sources = [
        source for source in sources
        if source["id"] not in {"bbc_news_world_rss", "deutsche_welle_rss", "al_jazeera_english_rss", "euronews_english_rss", "data_gov", "eu_data", "uk_data"}
    ]
    assert all(source["enabled"] is True for source in implemented_sources)
    assert all(
        source["status"] == "connector_implemented_not_live_verified"
        for source in implemented_sources
    )
    assert all(source["enabled"] is False for source in catalogue_only_sources)
    assert all(
        source["status"] == "catalogued_not_connected"
        for source in catalogue_only_sources
    )
    bbc = next(source for source in sources if source["id"] == "bbc_news_world_rss")
    assert bbc["access_mode"] == "rss"
    assert bbc["documentation_url"] == "https://feeds.bbci.co.uk/news/world/rss.xml"
    dw = next(source for source in sources if source["id"] == "deutsche_welle_rss")
    assert dw["access_mode"] == "rss"
    assert dw["documentation_url"] == "https://rss.dw.com/rdf/rss-en-all"
    al_jazeera = next(source for source in sources if source["id"] == "al_jazeera_english_rss")
    assert al_jazeera["access_mode"] == "rss"
    assert al_jazeera["documentation_url"] == "https://www.aljazeera.com/xml/rss/all.xml"
    euronews = next(source for source in sources if source["id"] == "euronews_english_rss")
    assert euronews["access_mode"] == "rss"
    assert euronews["documentation_url"] == "https://www.euronews.com/rss"


def test_source_registry_category_filter(client):
    response = client.get(
        "/v1/sources?category=academic",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 200
    assert {source["id"] for source in response.json()} == {"openalex", "crossref"}


def test_source_registry_rejects_blank_category(client):
    response = client.get(
        "/v1/sources?category=%20",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 422


def test_eu_data_connector_requires_api_key(client):
    response = client.get("/v1/collect/government/eu-data?q=climate")
    assert response.status_code == 401


def test_eu_data_connector_returns_normalized_catalogue_results(client, monkeypatch):
    expected = [{
        "source_id": "eu_data",
        "title": "European Climate Dataset",
        "url": "https://data.europa.eu/data/datasets/european-climate",
        "publisher": "European Environment Agency",
        "modified_at": "2026-11-15T10:00:00Z",
        "excerpt": "European climate observations",
    }]
    calls = []
    def fake_search(query, limit):
        calls.append((query, limit))
        return expected

    monkeypatch.setattr(api_main, "search_eu_data", fake_search)
    response = client.get(
        "/v1/collect/government/eu-data?q=%20climate%20&limit=5",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 200
    assert response.json() == {"source_id": "eu_data", "query": "climate", "items": expected}
    assert calls == [("climate", 5)]


@pytest.mark.parametrize("path", [
    "/v1/collect/government/eu-data?q=x",
    "/v1/collect/government/eu-data?q=climate&limit=21",
])
def test_eu_data_connector_rejects_invalid_query_and_limit(client, path):
    response = client.get(path, headers={"X-API-Key": "test-api-key"})
    assert response.status_code == 422


def test_eu_data_connector_isolates_provider_timeout(client, monkeypatch):
    import httpx

    def timeout(query, limit):
        raise httpx.TimeoutException("private upstream details")

    monkeypatch.setattr(api_main, "search_eu_data", timeout)
    response = client.get(
        "/v1/collect/government/eu-data?q=climate",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 504
    assert response.json()["detail"] == "Government source timed out"


def test_uk_data_connector_requires_api_key(client):
    response = client.get("/v1/collect/government/uk-data?q=climate")
    assert response.status_code == 401


def test_uk_data_connector_returns_normalized_catalogue_results(client, monkeypatch):
    expected = [{
        "source_id": "uk_data",
        "title": "UK Climate Observations",
        "url": "https://www.data.gov.uk/dataset/uk-climate-observations",
        "publisher": "Met Office",
        "modified_at": "2026-11-20T09:00:00Z",
        "excerpt": "Public climate observations",
    }]
    calls = []

    def fake_search(query, limit):
        calls.append((query, limit))
        return expected

    monkeypatch.setattr(api_main, "search_uk_data", fake_search)
    response = client.get(
        "/v1/collect/government/uk-data?q=%20climate%20&limit=5",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 200
    assert response.json() == {"source_id": "uk_data", "query": "climate", "items": expected}
    assert calls == [("climate", 5)]


@pytest.mark.parametrize("path", [
    "/v1/collect/government/uk-data?q=x",
    "/v1/collect/government/uk-data?q=climate&limit=21",
])
def test_uk_data_connector_rejects_invalid_query_and_limit(client, path):
    response = client.get(path, headers={"X-API-Key": "test-api-key"})
    assert response.status_code == 422


def test_uk_data_connector_isolates_provider_timeout(client, monkeypatch):
    import httpx

    def timeout(query, limit):
        raise httpx.TimeoutException("private upstream details")

    monkeypatch.setattr(api_main, "search_uk_data", timeout)
    response = client.get(
        "/v1/collect/government/uk-data?q=climate",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 504
    assert response.json()["detail"] == "Government source timed out"


def test_data_gov_connector_requires_api_key(client):
    response = client.get("/v1/collect/government/data-gov?q=climate")
    assert response.status_code == 401


def test_data_gov_connector_returns_normalized_catalogue_results(client, monkeypatch):
    expected = [{
        "source_id": "data_gov",
        "title": "Climate Data",
        "url": "https://catalog.data.gov/dataset/climate-data",
        "publisher": "NOAA",
        "modified_at": "2026-11-01T00:00:00",
        "excerpt": "Public climate observations",
    }]
    calls = []
    def fake_search(query, limit):
        calls.append((query, limit))
        return expected

    monkeypatch.setattr(api_main, "search_data_gov", fake_search)
    response = client.get(
        "/v1/collect/government/data-gov?q=%20climate%20&limit=5",
        headers={"X-API-Key": "test-api-key"},
    )

    assert response.status_code == 200
    assert response.json() == {"source_id": "data_gov", "query": "climate", "items": expected}
    assert calls == [("climate", 5)]


@pytest.mark.parametrize("path", [
    "/v1/collect/government/data-gov?q=x",
    "/v1/collect/government/data-gov?q=climate&limit=21",
])
def test_data_gov_connector_rejects_invalid_query_and_limit(client, path):
    response = client.get(path, headers={"X-API-Key": "test-api-key"})
    assert response.status_code == 422


def test_data_gov_connector_isolates_provider_timeout(client, monkeypatch):
    import httpx

    def timeout(query, limit):
        raise httpx.TimeoutException("private upstream details")

    monkeypatch.setattr(api_main, "search_data_gov", timeout)
    response = client.get(
        "/v1/collect/government/data-gov?q=climate",
        headers={"X-API-Key": "test-api-key"},
    )
    assert response.status_code == 504
    assert response.json()["detail"] == "Government source timed out"

