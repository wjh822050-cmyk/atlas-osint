"""Bounded connector for the official UK Data.gov.uk CKAN catalogue API."""

import re

import httpx


UK_DATA_API = "https://ckan.publishing.service.gov.uk/api/3/action/package_search"
REQUEST_TIMEOUT_SECONDS = 8.0
MAX_RESULTS = 20
USER_AGENT = "ATLAS-OSINT-Personal/1.0 (public-data research)"


def search_uk_data(query: str, limit: int = 10) -> list[dict]:
    """Search UK catalogue metadata only; never downloads dataset resources."""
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
        response = client.post(
            UK_DATA_API,
            json={"q": normalized_query, "rows": limit},
        )
        response.raise_for_status()
        payload = response.json()

    if not isinstance(payload, dict) or payload.get("success") is not True:
        raise ValueError("UK Data.gov.uk returned an invalid catalogue response")
    result = payload.get("result")
    if not isinstance(result, dict) or not isinstance(result.get("results"), list):
        raise ValueError("UK Data.gov.uk returned an invalid dataset list")

    items = []
    for dataset in result["results"][:limit]:
        if not isinstance(dataset, dict):
            continue
        slug = dataset.get("name")
        title = dataset.get("title")
        if not isinstance(slug, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,200}", slug):
            continue
        if not isinstance(title, str) or not title.strip():
            continue
        organization = dataset.get("organization")
        organization = organization if isinstance(organization, dict) else {}
        publisher = organization.get("title")
        modified = dataset.get("metadata_modified")
        excerpt = dataset.get("notes")
        items.append(
            {
                "source_id": "uk_data",
                "title": title.strip()[:500],
                "url": f"https://www.data.gov.uk/dataset/{slug}",
                "publisher": publisher.strip()[:200] if isinstance(publisher, str) and publisher.strip() else None,
                "modified_at": modified[:80] if isinstance(modified, str) else None,
                "excerpt": excerpt.strip()[:1000] if isinstance(excerpt, str) and excerpt.strip() else None,
            }
        )
    return items
