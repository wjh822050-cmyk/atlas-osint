import pytest

from app import government_data


class FakeResponse:
    def __init__(self, payload):
        self.payload = payload

    def raise_for_status(self):
        return None

    def json(self):
        return self.payload


class FakeClient:
    def __init__(self, response):
        self.response = response
        self.calls = []

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, traceback):
        return False

    def get(self, url, params):
        self.calls.append((url, params))
        return self.response


def test_data_gov_search_normalizes_catalogue_metadata(monkeypatch):
    client = FakeClient(FakeResponse({
        "success": True,
        "result": {
            "results": [{
                "name": "climate-observations",
                "title": " Climate Observations ",
                "notes": " Public climate observations ",
                "metadata_modified": "2026-11-01T00:00:00",
                "organization": {"title": " NOAA "},
            }]
        },
    }))
    monkeypatch.setattr(government_data.httpx, "Client", lambda **kwargs: client)

    results = government_data.search_data_gov(" climate ", limit=3)

    assert results == [{
        "source_id": "data_gov",
        "title": "Climate Observations",
        "url": "https://catalog.data.gov/dataset/climate-observations",
        "publisher": "NOAA",
        "modified_at": "2026-11-01T00:00:00",
        "excerpt": "Public climate observations",
    }]
    assert client.calls == [(
        government_data.DATA_GOV_API,
        {"q": "climate", "rows": 3},
    )]


def test_data_gov_search_rejects_invalid_catalogue_payload(monkeypatch):
    client = FakeClient(FakeResponse({"success": False}))
    monkeypatch.setattr(government_data.httpx, "Client", lambda **kwargs: client)

    with pytest.raises(ValueError, match="invalid catalogue response"):
        government_data.search_data_gov("climate")


@pytest.mark.parametrize("query,limit", [(" ", 10), ("x", 10), ("climate", 0), ("climate", 21)])
def test_data_gov_search_rejects_invalid_input_before_network(query, limit):
    with pytest.raises(ValueError):
        government_data.search_data_gov(query, limit)
