"""Bounded GDELT DOC 2.0 article collector with normalized provenance."""

import hashlib
import json
import re
import threading
import time
from datetime import datetime, timezone
from urllib.parse import urlsplit

import httpx

GDELT_DOC_URL = "https://api.gdeltproject.org/api/v2/doc/doc"
REQUEST_TIMEOUT_SECONDS = 10.0
MIN_REQUEST_INTERVAL_SECONDS = 5.0
MAX_ATTEMPTS = 2
_ALLOWED_TIMESPANS = {"15min", "1h", "6h", "12h", "1d", "3d", "7d", "30d", "3m"}
_rate_lock = threading.Lock()
_last_request_at = 0.0


class GDELTProviderError(Exception):
    """A safe, non-payload-bearing provider failure."""


def _wait_for_rate_limit() -> None:
    global _last_request_at
    with _rate_lock:
        elapsed = time.monotonic() - _last_request_at
        delay = MIN_REQUEST_INTERVAL_SECONDS - elapsed
        if delay > 0:
            time.sleep(delay)
        _last_request_at = time.monotonic()


def _published_at(value: object) -> datetime | None:
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        return datetime.strptime(value.strip(), "%Y%m%dT%H%M%SZ").replace(tzinfo=timezone.utc)
    except ValueError:
        return None


def _safe_article(article: object) -> dict | None:
    if not isinstance(article, dict):
        return None
    title = article.get("title")
    url = article.get("url")
    if not isinstance(title, str) or not title.strip() or len(title.strip()) > 500:
        return None
    if not isinstance(url, str) or len(url) > 2048 or any(ch.isspace() for ch in url):
        return None
    try:
        parsed = urlsplit(url.strip())
        _ = parsed.port
    except ValueError:
        return None
    if parsed.scheme.lower() not in {"http", "https"} or not parsed.hostname:
        return None

    provenance = {
        "provider": "GDELT Project",
        "domain": str(article.get("domain") or "")[:255],
        "language": str(article.get("language") or "")[:32],
        "source_country": str(article.get("sourcecountry") or "")[:64],
    }
    canonical = {
        "title": title.strip(),
        "url": url.strip(),
        "seendate": article.get("seendate"),
        **provenance,
    }
    digest = hashlib.sha256(
        json.dumps(canonical, sort_keys=True, ensure_ascii=False).encode("utf-8")
    ).hexdigest()
    excerpt = " | ".join(
        f"{key}={value}" for key, value in provenance.items() if value
    )[:10000] or "Provider: GDELT Project"
    return {
        "title": title.strip(),
        "url": url.strip(),
        "source_name": "GDELT Project",
        "source_type": "news",
        "published_at": _published_at(article.get("seendate")),
        "collected_at": datetime.now(timezone.utc),
        "excerpt": excerpt,
        "content_hash": digest,
    }


def search_articles(query: str, timespan: str = "1d", maxrecords: int = 25) -> list[dict]:
    """Fetch and normalize a small bounded article list from GDELT DOC 2.0."""
    normalized_query = query.strip()
    if not 2 <= len(normalized_query) <= 200:
        raise ValueError("query must contain 2 to 200 characters")
    if timespan not in _ALLOWED_TIMESPANS:
        raise ValueError("unsupported GDELT timespan")
    if not 1 <= maxrecords <= 50:
        raise ValueError("maxrecords must be between 1 and 50")

    params = {
        "query": normalized_query,
        "mode": "ArtList",
        "format": "json",
        "maxrecords": maxrecords,
        "timespan": timespan,
        "sort": "DateDesc",
    }
    response = None
    for attempt in range(MAX_ATTEMPTS):
        _wait_for_rate_limit()
        try:
            response = httpx.get(
                GDELT_DOC_URL,
                params=params,
                headers={
                    "Accept": "application/json",
                    "User-Agent": "ATLAS-OSINT-Personal/1.0 (public-source research)",
                },
                timeout=REQUEST_TIMEOUT_SECONDS,
            )
        except httpx.TimeoutException as exc:
            if attempt + 1 < MAX_ATTEMPTS:
                time.sleep(MIN_REQUEST_INTERVAL_SECONDS)
                continue
            raise GDELTProviderError("GDELT request timed out") from exc
        except httpx.HTTPError as exc:
            if attempt + 1 < MAX_ATTEMPTS:
                time.sleep(MIN_REQUEST_INTERVAL_SECONDS)
                continue
            raise GDELTProviderError("GDELT network request failed") from exc

        if response.status_code == 429 or response.status_code >= 500:
            if attempt + 1 < MAX_ATTEMPTS:
                retry_after = response.headers.get("Retry-After", "")
                try:
                    delay = min(30.0, max(MIN_REQUEST_INTERVAL_SECONDS, float(retry_after)))
                except ValueError:
                    delay = MIN_REQUEST_INTERVAL_SECONDS
                time.sleep(delay)
                continue
            raise GDELTProviderError("GDELT is temporarily unavailable or rate limited")
        if response.status_code < 200 or response.status_code >= 300:
            raise GDELTProviderError("GDELT rejected the request")
        content_type = response.headers.get("Content-Type", "").lower()
        if "json" not in content_type:
            raise GDELTProviderError("GDELT returned a non-JSON response")
        try:
            payload = response.json()
        except (ValueError, json.JSONDecodeError) as exc:
            raise GDELTProviderError("GDELT returned invalid JSON") from exc
        if not isinstance(payload, dict) or not isinstance(payload.get("articles", []), list):
            raise GDELTProviderError("GDELT response has an unexpected structure")
        normalized = []
        for item in payload.get("articles", []):
            record = _safe_article(item)
            if record is not None:
                normalized.append(record)
        return normalized

    raise GDELTProviderError("GDELT request could not be completed")
