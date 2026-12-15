"""Persist bounded Gmail import progress without retaining message content."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0011_gmail_import_batches"
down_revision = "0010_split_ledger"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create owner-scoped Gmail import checkpoints."""
    op.create_table(
        "gmail_import_batches",
        sa.Column("owner_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("batch_id", GUID(), primary_key=True),
        sa.Column("mailbox", sa.String(64), nullable=False),
        sa.Column("date_from", sa.Date(), nullable=False),
        sa.Column("date_to", sa.Date(), nullable=False),
        sa.Column("status", sa.String(32), nullable=False),
        sa.Column("cursor", sa.String(2048), nullable=True),
        sa.Column("pending_ids", sa.JSON(), nullable=False),
        sa.Column("at_last_page", sa.Boolean(), nullable=False),
        sa.Column("staged", sa.Integer(), nullable=False),
        sa.Column("duplicates", sa.Integer(), nullable=False),
        sa.Column("skipped", sa.Integer(), nullable=False),
        sa.Column("failed", sa.Integer(), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False),
        sa.Column("error_code", sa.String(40), nullable=True),
        sa.Column("retry_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
    )


def downgrade() -> None:
    """Remove only batch progress, retaining staged candidates and ledger history."""
    op.drop_table("gmail_import_batches")
