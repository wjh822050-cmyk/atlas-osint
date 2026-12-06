from sqlalchemy import create_engine, inspect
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
