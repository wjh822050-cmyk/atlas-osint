"""Curated metadata for public-source connectors and planned providers.

A connector marked implemented is available through the API but may still require
a controlled live-provider smoke test. Catalogue-only providers remain disabled.
"""

SOURCE_REGISTRY = [
    {
        "id": "bbc_news_world_rss",
        "name": "BBC News · World RSS",
        "category": "news",
        "jurisdiction": "global",
        "languages": ["en"],
        "access_mode": "rss",
        "official_url": "https://www.bbc.com/news",
        "documentation_url": "https://feeds.bbci.co.uk/news/world/rss.xml",
        "terms_url": "https://downloads.bbc.co.uk/usingthebbc/bbc_terms_of_use_19September2022english.pdf",
        "authentication_required": False,
        "status": "connector_implemented_not_live_verified",
        "enabled": True,
    },
    {
        "id": "deutsche_welle_rss",
        "name": "Deutsche Welle · English RSS",
        "category": "news",
        "jurisdiction": "global",
        "languages": ["en"],
        "access_mode": "rss",
        "official_url": "https://www.dw.com/en",
        "documentation_url": "https://rss.dw.com/rdf/rss-en-all",
        "authentication_required": False,
        "status": "connector_implemented_not_live_verified",
        "enabled": True,
    },
    {
        "id": "al_jazeera_english_rss",
        "name": "Al Jazeera English · Global RSS",
        "category": "news",
        "jurisdiction": "global",
        "languages": ["en"],
        "access_mode": "rss",
        "official_url": "https://www.aljazeera.com/",
        "documentation_url": "https://www.aljazeera.com/xml/rss/all.xml",
        "authentication_required": False,
        "status": "connector_implemented_not_live_verified",
        "enabled": True,
    },
    {
        "id": "euronews_english_rss",
        "name": "Euronews · English Global RSS",
        "category": "news",
        "jurisdiction": "global",
        "languages": ["en"],
        "access_mode": "rss",
        "official_url": "https://www.euronews.com/",
        "documentation_url": "https://www.euronews.com/rss",
        "authentication_required": False,
        "status": "connector_implemented_not_live_verified",
        "enabled": True,
    },
    {
        "id": "openalex",
        "name": "OpenAlex",
        "category": "academic",
        "jurisdiction": "global",
        "languages": ["multilingual"],
        "access_mode": "documented_api",
        "official_url": "https://openalex.org/",
        "documentation_url": "https://docs.openalex.org/",
        "terms_url": "https://openalex.org/terms",
        "authentication_required": False,
        "status": "catalogued_not_connected",
        "enabled": False,
    },
    {
        "id": "crossref",
        "name": "Crossref REST API",
        "category": "academic",
        "jurisdiction": "global",
        "languages": ["multilingual"],
        "access_mode": "documented_api",
        "official_url": "https://www.crossref.org/",
        "documentation_url": "https://api.crossref.org/",
        "terms_url": "https://www.crossref.org/documentation/retrieve-metadata/rest-api/",
        "authentication_required": False,
        "status": "catalogued_not_connected",
        "enabled": False,
    },
    {
        "id": "sec_edgar",
        "name": "U.S. SEC EDGAR",
        "category": "company",
        "jurisdiction": "United States",
        "languages": ["en"],
        "access_mode": "documented_api",
        "official_url": "https://www.sec.gov/edgar",
        "documentation_url": "https://www.sec.gov/edgar/sec-api-documentation",
        "terms_url": "https://www.sec.gov/privacy.htm",
        "authentication_required": False,
        "status": "catalogued_not_connected",
        "enabled": False,
    },
    {
        "id": "data_gov",
        "name": "Data.gov",
        "category": "government",
        "jurisdiction": "United States",
        "languages": ["en"],
        "access_mode": "open_data_catalog",
        "official_url": "https://www.data.gov/",
        "documentation_url": "https://catalog.data.gov/api/3/action/package_search",
        "terms_url": "https://www.usa.gov/government-works",
        "authentication_required": False,
        "status": "connector_implemented_not_live_verified",
        "enabled": True,
    },
]


def list_sources(category: str | None = None) -> list[dict]:
    """Return a copy of the catalogue, optionally filtered by category."""
    rows = SOURCE_REGISTRY
    if category is not None:
        normalized = category.strip().lower()
        rows = [row for row in rows if row["category"] == normalized]
    return [dict(row, languages=list(row["languages"])) for row in rows]
