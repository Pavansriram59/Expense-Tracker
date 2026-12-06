"""Persist pending structured transaction observations."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0003_pending_candidates"
down_revision = "0002_users_and_refresh_tokens"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create the owner-scoped pending candidate store."""
    op.create_table(
        "transaction_candidates",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("owner_id", GUID(), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("source", sa.String(32), nullable=False),
        sa.Column("namespace", sa.String(200), nullable=False),
        sa.Column("delivery_id", sa.String(200), nullable=False),
        sa.Column("import_batch_id", GUID()),
        sa.Column("facts", sa.JSON(), nullable=False),
        sa.UniqueConstraint(
            "owner_id",
            "source",
            "namespace",
            "delivery_id",
            name="uq_candidate_delivery",
        ),
    )


def downgrade() -> None:
    """Remove the pending store on explicit downgrade."""
    op.drop_table("transaction_candidates")
