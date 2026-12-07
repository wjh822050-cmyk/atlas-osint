"""Bounded connector for the official U.S. Data.gov CKAN catalogue."""

from urllib.parse import quote

import httpx


DATA_GOV_API = "https://catalog.data.gov/api/3/action/package_search"
REQUEST_TIMEOUT_SECONDS = 8.0
MAX_RESULTS = 20
USER_AGENT = "ATLAS-OSINT-Personal/1.0 (public-data research)"


def search_data_gov(query: str, limit: int = 10) -> list[dict]:
    """Search Data.gov metadata only; never downloads dataset resources."""
    normalized_query = query.strip()
    if not 2 <= len(normalized_query) <= 160:
        raise ValueError("query must contain 2..160 characters")
    if not 1 <= limit <= MAX_RESULTS:
        raise ValueError("limit must be 1..20")

    with httpx.Client(
        timeout=httpx.Timeout(REQUEST_TIMEOUT_SECONDS),
        follow_redirects=False,
        headers={"User-Agent": USER_AGENT, "Accept": "application/json"},
    ) as client:
        response = client.get(
            DATA_GOV_API,
            params={"q": normalized_query, "rows": limit},
        )
        response.raise_for_status()
        payload = response.json()

    if not isinstance(payload, dict) or payload.get("success") is not True:
        raise ValueError("Data.gov returned an invalid catalogue response")
    result = payload.get("result")
    datasets = result.get("results") if isinstance(result, dict) else None
    if not isinstance(datasets, list):
        raise ValueError("Data.gov returned an invalid dataset list")

    items = []
    for dataset in datasets[:limit]:
        if not isinstance(dataset, dict):
            continue
        name = dataset.get("name")
        title = dataset.get("title")
        if not isinstance(name, str) or not name.strip():
            continue
        if not isinstance(title, str) or not title.strip():
            continue
        notes = dataset.get("notes")
        organization = dataset.get("organization")
        publisher = organization.get("title") if isinstance(organization, dict) else None
        items.append(
            {
                "source_id": "data_gov",
                "title": title.strip()[:500],
                "url": "https://catalog.data.gov/dataset/" + quote(name.strip(), safe=""),
                "publisher": publisher.strip()[:200] if isinstance(publisher, str) and publisher.strip() else None,
                "modified_at": dataset.get("metadata_modified"),
                "excerpt": notes.strip()[:1000] if isinstance(notes, str) and notes.strip() else None,
            }
        )
    return items
