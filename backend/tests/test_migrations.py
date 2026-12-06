from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

from alembic import command
from alembic.config import Config
from sqlalchemy import (
    Column,
    DateTime,
    ForeignKey,
    Integer,
    MetaData,
    String,
    Table,
    Uuid,
    create_engine,
    inspect,
    text,
)


def test_alembic_adopts_existing_database_and_makes_manual_source_fields_nullable(tmp_path):
    database_path = tmp_path / "existing-atlas.db"
    url = f"sqlite:///{database_path}"
    metadata = MetaData()
    evidence = Table(
        "evidence",
        metadata,
        Column("id", Uuid(as_uuid=True), primary_key=True),
        Column("title", String(500), nullable=False),
        Column("url", String(2048), nullable=False),
        Column("source_name", String(200), nullable=False),
        Column("source_type", String(40), nullable=False),
        Column("published_at", DateTime(timezone=True), nullable=True),
        Column("collected_at", DateTime(timezone=True), nullable=False),
        Column("excerpt", String, nullable=True),
        Column("content_hash", String(64), nullable=True),
        Column("created_at", DateTime(timezone=True), nullable=False),
    )
    entities = Table(
        "entities",
        metadata,
        Column("id", Uuid(as_uuid=True), primary_key=True),
        Column("name", String(300), nullable=False),
        Column("entity_type", String(40), nullable=False),
        Column("canonical_key", String(400), nullable=False, unique=True),
        Column("description", String, nullable=True),
        Column("created_at", DateTime(timezone=True), nullable=False),
    )
    mentions = Table(
        "entity_mentions",
        metadata,
        Column("id", Uuid(as_uuid=True), primary_key=True),
        Column("evidence_id", Uuid(as_uuid=True), ForeignKey("evidence.id", ondelete="CASCADE"), nullable=False),
        Column("entity_id", Uuid(as_uuid=True), ForeignKey("entities.id", ondelete="CASCADE"), nullable=False),
        Column("context", String, nullable=True),
    )

    engine = create_engine(url)
    metadata.create_all(engine)
    evidence_id = uuid4()
    entity_id = uuid4()
    mention_id = uuid4()
    created = datetime(2026, 12, 6, 12, 0, tzinfo=timezone.utc)
    with engine.begin() as connection:
        connection.execute(evidence.insert().values(
            id=evidence_id,
            title="Existing source",
            url="https://example.org/source",
            source_name="Existing Publisher",
            source_type="web",
            published_at=None,
            collected_at=created,
            excerpt=None,
            content_hash=None,
            created_at=created,
        ))
        connection.execute(entities.insert().values(
            id=entity_id,
            name="Example entity",
            entity_type="organization",
            canonical_key="org:example",
            description=None,
            created_at=created,
        ))
        connection.execute(mentions.insert().values(
            id=mention_id,
            evidence_id=evidence_id,
            entity_id=entity_id,
            context="Previously linked",
        ))
    engine.dispose()

    config = Config(str(Path(__file__).parents[1] / "alembic.ini"))
    config.set_main_option("sqlalchemy.url", url)
    command.upgrade(config, "head")

    migrated_engine = create_engine(url)
    columns = {column["name"]: column for column in inspect(migrated_engine).get_columns("evidence")}
    assert columns["source_name"]["nullable"] is True
    assert columns["collected_at"]["nullable"] is True
    with migrated_engine.connect() as connection:
        assert connection.execute(text("SELECT COUNT(*) FROM evidence")).scalar_one() == 1
        assert connection.execute(text("SELECT COUNT(*) FROM entities")).scalar_one() == 1
        assert connection.execute(text("SELECT COUNT(*) FROM entity_mentions")).scalar_one() == 1
        assert connection.execute(text("PRAGMA foreign_key_check")).all() == []
    migrated_engine.dispose()
