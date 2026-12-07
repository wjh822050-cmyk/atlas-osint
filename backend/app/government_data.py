"""Bounded connector for the current public U.S. Data.gov catalogue API."""

import re

import httpx


DATA_GOV_API = "https://catalog.data.gov/search"
REQUEST_TIMEOUT_SECONDS = 8.0
MAX_RESULTS = 20
USER_AGENT = "ATLAS-OSINT-Personal/1.0 (public-data research)"


def search_data_gov(query: str, limit: int = 10) -> list[dict]:
    """Search Data.gov catalogue metadata only; never downloads dataset resources."""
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
            params={"q": normalized_query, "per_page": limit},
        )
        response.raise_for_status()
        payload = response.json()

    if not isinstance(payload, dict):
        raise ValueError("Data.gov returned an invalid catalogue response")
    datasets = payload.get("results")
    if not isinstance(datasets, list):
        raise ValueError("Data.gov returned an invalid dataset list")

    items = []
    for dataset in datasets[:limit]:
        if not isinstance(dataset, dict):
            continue
        slug = dataset.get("slug")
        title = dataset.get("title")
        if not isinstance(slug, str) or not re.fullmatch(r"[A-Za-z0-9-]{1,200}", slug):
            continue
        if not isinstance(title, str) or not title.strip():
            continue
        dcat = dataset.get("dcat")
        dcat = dcat if isinstance(dcat, dict) else {}
        publisher = dataset.get("publisher")
        if not isinstance(publisher, str) or not publisher.strip():
            publisher_data = dcat.get("publisher")
            publisher = publisher_data.get("name") if isinstance(publisher_data, dict) else None
        modified = dataset.get("modified") or dcat.get("modified")
        excerpt = dataset.get("description") or dcat.get("description")
        items.append(
            {
                "source_id": "data_gov",
                "title": title.strip()[:500],
                "url": f"https://catalog.data.gov/dataset/{slug}",
                "publisher": publisher.strip()[:200] if isinstance(publisher, str) and publisher.strip() else None,
                "modified_at": modified[:80] if isinstance(modified, str) else None,
                "excerpt": excerpt.strip()[:1000] if isinstance(excerpt, str) and excerpt.strip() else None,
            }
        )
    return items
