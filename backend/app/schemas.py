from datetime import datetime
from uuid import UUID
from pydantic import BaseModel, ConfigDict, Field, HttpUrl

class EvidenceCreate(BaseModel):
    title: str = Field(min_length=1, max_length=500)
    url: HttpUrl
    source_name: str = Field(min_length=1, max_length=200)
    source_type: str = Field(default="web", min_length=1, max_length=40)
    published_at: datetime | None = None
    excerpt: str | None = Field(default=None, max_length=10000)
    content_hash: str | None = Field(default=None, pattern=r"^[a-fA-F0-9]{64}$")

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
    description: str | None = None

class EntityRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: UUID
    name: str
    entity_type: str
    canonical_key: str
    description: str | None
    created_at: datetime
