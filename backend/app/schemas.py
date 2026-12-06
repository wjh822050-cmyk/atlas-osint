from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, HttpUrl, field_validator


def _strip_required_text(value: str) -> str:
    normalized = value.strip()
    if not normalized:
        raise ValueError("Value must not be blank")
    return normalized


class EvidenceCreate(BaseModel):
    title: str = Field(min_length=1, max_length=500)
    url: HttpUrl
    source_name: str = Field(min_length=1, max_length=200)
    source_type: str = Field(default="web", min_length=1, max_length=40)
    published_at: datetime | None = None
    excerpt: str | None = Field(default=None, max_length=10000)
    content_hash: str | None = Field(default=None, pattern=r"^[a-fA-F0-9]{64}$")

    @field_validator("title", "source_name", "source_type")
    @classmethod
    def normalize_required_text(cls, value: str) -> str:
        return _strip_required_text(value)

    @field_validator("url")
    @classmethod
    def enforce_url_length(cls, value: HttpUrl) -> HttpUrl:
        if len(str(value)) > 2048:
            raise ValueError("URL must not exceed 2048 characters")
        return value

    @field_validator("excerpt")
    @classmethod
    def normalize_excerpt(cls, value: str | None) -> str | None:
        if value is None:
            return None
        return value.strip() or None


class EvidenceRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: UUID
    title: str
    url: str
    source_name: str
    source_type: str
    published_at: datetime | None
    collected_at: datetime
    excerpt: str | None
    content_hash: str | None
    created_at: datetime


class EvidencePage(BaseModel):
    items: list[EvidenceRead]
    limit: int
    offset: int
    total: int


class EntityCreate(BaseModel):
    name: str = Field(min_length=1, max_length=300)
    entity_type: str = Field(min_length=1, max_length=40)
    canonical_key: str = Field(min_length=1, max_length=400)
    description: str | None = Field(default=None, max_length=10000)

    @field_validator("name", "entity_type", "canonical_key")
    @classmethod
    def normalize_required_text(cls, value: str) -> str:
        return _strip_required_text(value)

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
