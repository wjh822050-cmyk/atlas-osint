"""Create missing baseline tables without destructively recreating existing ones."""

from alembic import op

from app.database import Base
from app import models  # noqa: F401

revision = "20261206_0001"
down_revision = None
branch_labels = None
depends_on = None


def upgrade():
    # checkfirst=True allows an existing pre-Alembic installation to be adopted safely.
    Base.metadata.create_all(bind=op.get_bind(), checkfirst=True)


def downgrade():
    # This is an adoption baseline and may point at pre-existing user data.
    # It intentionally does not drop tables during downgrade.
    pass
