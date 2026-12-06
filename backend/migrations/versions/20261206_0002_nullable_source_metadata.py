"""Allow manually saved evidence without fabricated publisher/collection metadata."""

import sqlalchemy as sa
from alembic import op

revision = "20261206_0002"
down_revision = "20261206_0001"
branch_labels = None
depends_on = None


def upgrade():
    bind = op.get_bind()
    if "evidence" not in sa.inspect(bind).get_table_names():
        return
    columns = {column["name"]: column for column in sa.inspect(bind).get_columns("evidence")}
    changes = []
    if "source_name" in columns and not columns["source_name"]["nullable"]:
        changes.append(("source_name", sa.String(length=200)))
    if "collected_at" in columns and not columns["collected_at"]["nullable"]:
        changes.append(("collected_at", sa.DateTime(timezone=True)))
    if not changes:
        return

    if bind.dialect.name == "sqlite":
        with op.batch_alter_table("evidence", recreate="always") as batch_op:
            for column_name, column_type in changes:
                batch_op.alter_column(
                    column_name,
                    existing_type=column_type,
                    nullable=True,
                )
    else:
        for column_name, column_type in changes:
            op.alter_column(
                "evidence",
                column_name,
                existing_type=column_type,
                nullable=True,
            )


def downgrade():
    bind = op.get_bind()
    if "evidence" not in sa.inspect(bind).get_table_names():
        return
    for column_name in ("source_name", "collected_at"):
        result = bind.execute(
            sa.text(f"SELECT COUNT(*) FROM evidence WHERE {column_name} IS NULL")
        ).scalar_one()
        if result:
            raise RuntimeError(
                f"Cannot downgrade: evidence.{column_name} contains NULL values"
            )
    if bind.dialect.name == "sqlite":
        with op.batch_alter_table("evidence", recreate="always") as batch_op:
            batch_op.alter_column(
                "source_name", existing_type=sa.String(length=200), nullable=False
            )
            batch_op.alter_column(
                "collected_at", existing_type=sa.DateTime(timezone=True), nullable=False
            )
    else:
        op.alter_column(
            "evidence", "source_name",
            existing_type=sa.String(length=200), nullable=False
        )
        op.alter_column(
            "evidence", "collected_at",
            existing_type=sa.DateTime(timezone=True), nullable=False
        )
