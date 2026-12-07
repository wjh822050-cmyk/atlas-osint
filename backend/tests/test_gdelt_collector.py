from datetime import datetime, timezone

import httpx
import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app import security
from app.database import Base, get_db
from app.gdelt_collector import GDELTProviderError, search_articles
from app.main import app


@pytest.fixture
def client(monkeypatch):
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    testing_sessions = sessionmaker(bind=engine, autoflush=False, autocommit=False)
    Base.metadata.create_all(bind=engine)

    def override_get_db():
        db = testing_sessions()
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


def _article(title="Example headline", url="https://news.example.org/story/1"):
    return {
        "title": title,
        "url": url,
        "seendate": "20261207T090000Z",
        "domain": "news.example.org",
        "language": "English",
        "sourcecountry": "United States",
    }


class _FakeResponse:
    def __init__(self, payload=None, status_code=200, content_type="application/json", headers=None):
        self._payload = payload
        self.status_code = status_code
        self.headers = {"Content-Type": content_type, **(headers or {})}

    def json(self):
        return self._payload


@pytest.fixture
def fast_gdelt(monkeypatch):
    monkeypatch.setattr("app.gdelt_collector._wait_for_rate_limit", lambda: None)
    monkeypatch.setattr("app.gdelt_collector.time.sleep", lambda _seconds: None)


def test_gdelt_normalizes_article_and_provenance(monkeypatch, fast_gdelt):
    monkeypatch.setattr(
        "app.gdelt_collector.httpx.get",
        lambda *args, **kwargs: _FakeResponse({"articles": [_article()]}),
    )

    records = search_articles("climate policy", "1d", 10)

    assert len(records) == 1
    record = records[0]
    assert record["title"] == "Example headline"
    assert record["url"] == "https://news.example.org/story/1"
    assert record["source_name"] == "GDELT Project"
    assert record["source_type"] == "news"
    assert record["published_at"].isoformat() == "2026-12-07T09:00:00+00:00"
    assert "language=English" in record["excerpt"]
    assert len(record["content_hash"]) == 64


def test_gdelt_skips_malformed_articles(monkeypatch, fast_gdelt):
    monkeypatch.setattr(
        "app.gdelt_collector.httpx.get",
        lambda *args, **kwargs: _FakeResponse({
            "articles": [_article(), {"title": "bad", "url": "javascript:alert(1)"}, None]
        }),
    )

    assert len(search_articles("climate policy")) == 1


@pytest.mark.parametrize(
    "query,timespan,maxrecords",
    [(" ", "1d", 10), ("x", "1d", 10), ("valid query", "90d", 10), ("valid query", "1d", 51)],
)
def test_gdelt_rejects_unbounded_or_invalid_inputs(query, timespan, maxrecords):
    with pytest.raises(ValueError):
        search_articles(query, timespan, maxrecords)


def test_gdelt_rejects_non_json_success_response(monkeypatch, fast_gdelt):
    monkeypatch.setattr(
        "app.gdelt_collector.httpx.get",
        lambda *args, **kwargs: _FakeResponse("<html>bad request</html>", content_type="text/html"),
    )

    with pytest.raises(GDELTProviderError, match="non-JSON"):
        search_articles("climate policy")


def test_gdelt_retries_rate_limit_once(monkeypatch, fast_gdelt):
    responses = iter([
        _FakeResponse(status_code=429, headers={"Retry-After": "5"}),
        _FakeResponse({"articles": [_article()]}),
    ])
    calls = []
    monkeypatch.setattr(
        "app.gdelt_collector.httpx.get",
        lambda *args, **kwargs: (calls.append(kwargs) or next(responses)),
    )

    records = search_articles("climate policy")

    assert len(calls) == 2
    assert len(records) == 1


def test_gdelt_maps_timeout_to_safe_provider_error(monkeypatch, fast_gdelt):
    def timeout(*args, **kwargs):
        raise httpx.TimeoutException("private network detail")

    monkeypatch.setattr("app.gdelt_collector.httpx.get", timeout)

    with pytest.raises(GDELTProviderError, match="timed out"):
        search_articles("climate policy")


def test_gdelt_collection_endpoint_saves_and_deduplicates(client, monkeypatch, fast_gdelt):
    monkeypatch.setattr(
        "app.main.search_articles",
        lambda *args, **kwargs: [
            {
                "title": "Example headline",
                "url": "https://news.example.org/story/1",
                "source_name": "GDELT Project",
                "source_type": "news",
                "published_at": None,
                "collected_at": datetime.now(timezone.utc),
                "excerpt": "provider=GDELT Project | language=English",
                "content_hash": "a" * 64,
            },
            {
                "title": "Example headline",
                "url": "https://news.example.org/story/1",
                "source_name": "GDELT Project",
                "source_type": "news",
                "published_at": None,
                "collected_at": __import__("datetime").datetime.now(__import__("datetime").timezone.utc),
                "excerpt": "provider=GDELT Project | language=English",
                "content_hash": "a" * 64,
            },
        ],
    )
    headers = {"X-API-Key": "test-api-key"}
    first = client.post("/v1/collect/gdelt", headers=headers, json={"query": "climate policy"})
    second = client.post("/v1/collect/gdelt", headers=headers, json={"query": "climate policy"})

    assert first.status_code == 200
    assert first.json()["fetched_count"] == 2
    assert first.json()["saved_count"] == 1
    assert first.json()["duplicate_count"] == 1
    assert len(first.json()["items"]) == 1
    assert second.status_code == 200
    assert second.json()["saved_count"] == 0
    assert second.json()["duplicate_count"] == 2


def test_gdelt_collection_endpoint_requires_api_key(client):
    response = client.post("/v1/collect/gdelt", json={"query": "climate policy"})
    assert response.status_code == 401


def test_gdelt_collection_endpoint_maps_provider_outage(client, monkeypatch):
    def unavailable(*args, **kwargs):
        raise GDELTProviderError("GDELT is temporarily unavailable or rate limited")

    monkeypatch.setattr("app.main.search_articles", unavailable)
    response = client.post(
        "/v1/collect/gdelt",
        headers={"X-API-Key": "test-api-key"},
        json={"query": "climate policy"},
    )

    assert response.status_code == 503
    assert response.json()["detail"] == "GDELT is temporarily unavailable or rate limited"
