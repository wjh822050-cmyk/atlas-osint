import uuid

import pytest
from sqlalchemy import create_engine, inspect, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.database import Base
from app import models


def test_all_models_create_on_sqlite_and_uuid_defaults_work():
    engine = create_engine("sqlite:///:memory:")
    Base.metadata.create_all(engine)

    table_names = set(inspect(engine).get_table_names())
    assert {"evidence", "entities", "entity_mentions"} <= table_names

    with Session(engine) as session:
        evidence = models.Evidence(
            title="Public report",
            url="https://example.org/report",
            source_name="Example",
        )
        entity = models.Entity(
            name="Example Entity",
            entity_type="organization",
            canonical_key="example-entity",
        )
        session.add_all([evidence, entity])
        session.flush()

        assert evidence.id is not None
        assert entity.id is not None
        assert str(evidence.id)
        assert str(entity.id)

    engine.dispose()


def test_sqlite_rejects_entity_mentions_with_missing_foreign_keys():
    engine = create_engine("sqlite:///:memory:")
    Base.metadata.create_all(engine)

    with Session(engine) as session:
        session.add(
            models.EntityMention(
                evidence_id=uuid.uuid4(),
                entity_id=uuid.uuid4(),
            )
        )
        with pytest.raises(IntegrityError):
            session.flush()
        session.rollback()

    engine.dispose()


def test_deleting_evidence_removes_its_entity_mentions():
    engine = create_engine("sqlite:///:memory:")
    Base.metadata.create_all(engine)

    with Session(engine) as session:
        evidence = models.Evidence(
            title="Public report",
            url="https://example.org/report",
            source_name="Example",
        )
        entity = models.Entity(
            name="Example Entity",
            entity_type="organization",
            canonical_key="example-entity",
        )
        mention = models.EntityMention(context="mentioned in report")
        evidence.mentions.append(mention)
        entity.mentions.append(mention)
        session.add_all([evidence, entity])
        session.commit()

        mention_id = mention.id
        session.delete(evidence)
        session.commit()

        remaining = session.scalar(
            select(models.EntityMention).where(models.EntityMention.id == mention_id)
        )
        assert remaining is None

    engine.dispose()
