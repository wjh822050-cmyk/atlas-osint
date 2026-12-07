from datetime import datetime, timedelta, timezone
from typing import ClassVar
from urllib.parse import urlsplit
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator


SOURCE_TYPES = {
    "web",
    "news",
    "government",
    "company",
    "academic",
    "international_organization",
    "legal",
    "other",
}
ENTITY_TYPES = {"person", "company", "organization", "place", "event", "other"}


def _strip_required_text(value: str) -> str:
    normalized = value.strip()
    if not normalized:
        raise ValueError("Value must not be blank")
    return normalized


def _normalize_utc(value: datetime | None) -> datetime | None:
    if value is None:
        return None
    if value.tzinfo is None or value.utcoffset() != timedelta(0):
        raise ValueError("Timestamp must include a UTC timezone")
    return value.astimezone(timezone.utc)


def _normalize_url(value: str) -> str:
    normalized = value.strip()
    if not normalized or len(normalized) > 2048 or any(char.isspace() for char in normalized):
        raise ValueError("URL must be a non-empty HTTP(S) URL no longer than 2048 characters")
    try:
        parts = urlsplit(normalized)
        hostname = parts.hostname
        _ = parts.port
    except ValueError as exc:
        raise ValueError("URL must be a valid HTTP(S) URL") from exc
    if parts.scheme.lower() not in {"http", "https"} or not hostname:
        raise ValueError("URL must be a valid HTTP(S) URL")
    return normalized


class EvidenceCreate(BaseModel):
    id: UUID | None = None
    title: str = Field(min_length=1, max_length=500)
    url: str = Field(min_length=1, max_length=2048)
    source_name: str | None = Field(default=None, max_length=200)
    source_type: str = Field(default="web", min_length=1, max_length=40)
    published_at: datetime | None = None
    collected_at: datetime | None = None
    excerpt: str | None = Field(default=None, max_length=10000)
    content_hash: str | None = Field(default=None, pattern=r"^[a-fA-F0-9]{64}$")

    @field_validator("title")
    @classmethod
    def normalize_title(cls, value: str) -> str:
        return _strip_required_text(value)

    @field_validator("url")
    @classmethod
    def validate_url(cls, value: str) -> str:
        return _normalize_url(value)

    @field_validator("source_name")
    @classmethod
    def normalize_source_name(cls, value: str | None) -> str | None:
        if value is None:
            return None
        normalized = value.strip()
        return normalized or None

    @field_validator("source_type")
    @classmethod
    def validate_source_type(cls, value: str) -> str:
        normalized = _strip_required_text(value).lower()
        if normalized not in SOURCE_TYPES:
            raise ValueError("Unsupported evidence source type")
        return normalized

    @field_validator("published_at", "collected_at")
    @classmethod
    def validate_utc_timestamps(cls, value: datetime | None) -> datetime | None:
        return _normalize_utc(value)

    @field_validator("excerpt")
    @classmethod
    def normalize_excerpt(cls, value: str | None) -> str | None:
        if value is None:
            return None
        return value.strip() or None

    @field_validator("content_hash")
    @classmethod
    def normalize_content_hash(cls, value: str | None) -> str | None:
        return value.lower() if value is not None else None


class EvidenceRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    title: str
    url: str
    source_name: str | None
    source_type: str
    published_at: datetime | None
    collected_at: datetime | None
    excerpt: str | None
    content_hash: str | None
    created_at: datetime

    @field_validator("published_at", "collected_at", "created_at")
    @classmethod
    def normalize_database_timestamps(cls, value: datetime | None) -> datetime | None:
        # SQLite drops timezone metadata; all stored timestamps enter through UTC validators/defaults.
        if value is None:
            return None
        if value.tzinfo is None:
            return value.replace(tzinfo=timezone.utc)
        return value.astimezone(timezone.utc)


class EvidencePage(BaseModel):
    items: list[EvidenceRead]
    limit: int
    offset: int
    total: int


class EntityCreate(BaseModel):
    id: UUID | None = None
    name: str = Field(min_length=1, max_length=300)
    entity_type: str = Field(min_length=1, max_length=40)
    canonical_key: str = Field(min_length=1, max_length=400)
    description: str | None = Field(default=None, max_length=10000)

    @field_validator("name", "canonical_key")
    @classmethod
    def normalize_required_text(cls, value: str) -> str:
        return _strip_required_text(value)

    @field_validator("entity_type")
    @classmethod
    def validate_entity_type(cls, value: str) -> str:
        normalized = _strip_required_text(value).lower()
        if normalized not in ENTITY_TYPES:
            raise ValueError("Unsupported entity type")
        return normalized

    @field_validator("description")
    @classmethod
    def normalize_description(cls, value: str | None) -> str | None:
        if value is None:
            return None
        return value.strip() or None


class EntityRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    name: str
    entity_type: str
    canonical_key: str
    description: str | None
    created_at: datetime

    @field_validator("created_at")
    @classmethod
    def normalize_database_created_at(cls, value: datetime) -> datetime:
        if value.tzinfo is None:
            return value.replace(tzinfo=timezone.utc)
        return value.astimezone(timezone.utc)


class GDELTCollectRequest(BaseModel):
    query: str = Field(min_length=2, max_length=200)
    timespan: str = Field(default="1d", pattern=r"^(15min|1h|6h|12h|1d|3d|7d|30d|3m)$")
    maxrecords: int = Field(default=25, ge=1, le=50)

    @field_validator("query")
    @classmethod
    def normalize_gdelt_query(cls, value: str) -> str:
        return _strip_required_text(value)
