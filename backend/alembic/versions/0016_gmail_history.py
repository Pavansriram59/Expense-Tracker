"""Add resumable incremental Gmail checkpoints without changing ledger data."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0016_gmail_history"
down_revision = "0015_transaction_edit_receipts"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Keep legacy imports historical and add server-only sync state."""
    name = "gmail_import_batches"
    op.add_column(name, sa.Column("mode", sa.String(12), server_default="historical", nullable=False))
    op.add_column(name, sa.Column("stage", sa.String(12), server_default="historical", nullable=False))
    op.add_column(name, sa.Column("pages_processed", sa.Integer(), server_default="0", nullable=False))
    op.add_column(name, sa.Column("coverage_gap", sa.Boolean(), server_default=sa.false(), nullable=False))
    op.add_column(name, sa.Column("history_start", sa.String(32)))
    op.add_column(name, sa.Column("history_target", sa.String(32)))
    op.create_index("ix_gmail_import_owner_mailbox", name, ["owner_id", "mailbox", "mode", "status"])
    op.create_table(
        "gmail_history_checkpoints",
        sa.Column("owner_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("mailbox", sa.String(64), primary_key=True),
        sa.Column("history_id", sa.String(32), nullable=False),
    )
    op.create_table(
        "gmail_sync_aliases",
        sa.Column("owner_id", GUID(), primary_key=True),
        sa.Column("request_id", GUID(), primary_key=True),
        sa.Column("target_id", GUID(), nullable=False),
        sa.ForeignKeyConstraint(
            ["owner_id", "target_id"], ["gmail_import_batches.owner_id", "gmail_import_batches.batch_id"],
            ondelete="CASCADE",
        ),
    )


def downgrade() -> None:
    """Remove Phase 09B state, retaining historical batches and observations."""
    op.drop_table("gmail_sync_aliases")
    op.drop_table("gmail_history_checkpoints")
    op.drop_index("ix_gmail_import_owner_mailbox", table_name="gmail_import_batches")
    for column in ("history_target", "history_start", "coverage_gap", "pages_processed", "stage", "mode"):
        op.drop_column("gmail_import_batches", column)
