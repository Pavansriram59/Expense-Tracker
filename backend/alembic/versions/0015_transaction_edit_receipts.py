"""Add durable replay acknowledgements for keyed transaction updates."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0015_transaction_edit_receipts"
down_revision = "0014_recurring_finance"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Leave existing transactions and their revisions unchanged."""
    op.create_table(
        "transaction_edit_receipts",
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("mutation_key", sa.String(128), primary_key=True),
        sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("transaction_id", GUID(), nullable=False),
        sa.Column("version", sa.Integer(), nullable=False),
        sa.ForeignKeyConstraint(
            ["transaction_id", "version"],
            ["transaction_revisions.transaction_id", "transaction_revisions.version"],
            ondelete="CASCADE",
        ),
    )
    op.create_index(
        "ix_transaction_edit_receipts_revision",
        "transaction_edit_receipts",
        ["transaction_id", "version"],
    )


def downgrade() -> None:
    """Remove receipts without modifying the ledger or audit history."""
    op.drop_table("transaction_edit_receipts")
