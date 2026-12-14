"""Add the canonical ledger, audit, and review state to existing observations."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0008_transaction_ledger"
down_revision = "0007_financial_accounts"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create ledger tables and extend existing candidates without losing original facts."""
    op.create_table(
        "transactions",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column(
            "user_id",
            GUID(),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("account_id", GUID(), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("to_account_id", GUID(), sa.ForeignKey("accounts.id")),
        sa.Column("transaction_type", sa.String(8), nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("original_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("transaction_date", sa.DateTime(timezone=True), nullable=False),
        sa.Column("category", sa.String(80)),
        sa.Column("description", sa.String(200)),
        sa.Column("notes", sa.String(1000)),
        sa.Column("payment_method", sa.String(40)),
        sa.Column("version", sa.Integer(), nullable=False),
        sa.Column("voided_at", sa.DateTime(timezone=True)),
        sa.Column("request_key", sa.String(128)),
        sa.Column("request_hash", sa.String(64)),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("user_id", "request_key", name="uq_transactions_request"),
        sa.CheckConstraint(
            "amount > 0 AND original_amount > 0", name="ck_transaction_positive"
        ),
        sa.CheckConstraint(
            "transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER')",
            name="ck_transaction_type",
        ),
        sa.CheckConstraint(
            "(transaction_type = 'TRANSFER' AND to_account_id IS NOT NULL AND to_account_id <> account_id)"
            " OR (transaction_type <> 'TRANSFER' AND to_account_id IS NULL)",
            name="ck_transaction_legs",
        ),
    )
    op.create_index(
        "ix_transactions_owner_date",
        "transactions",
        ["user_id", "transaction_date", "id"],
    )
    op.create_table(
        "transaction_revisions",
        sa.Column(
            "transaction_id",
            GUID(),
            sa.ForeignKey("transactions.id", ondelete="CASCADE"),
            primary_key=True,
        ),
        sa.Column("version", sa.Integer(), primary_key=True),
        sa.Column("operation", sa.String(16), nullable=False),
        sa.Column("recorded_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("snapshot", sa.JSON(), nullable=False),
    )
    table = "transaction_candidates"
    op.add_column(table, sa.Column("transaction_id", GUID()))
    op.create_foreign_key(
        "fk_candidate_posting", table, "transactions", ["transaction_id"], ["id"]
    )
    op.create_index(
        "ix_transaction_candidates_transaction_id", table, ["transaction_id"]
    )
    op.add_column(
        table,
        sa.Column("status", sa.String(12), nullable=False, server_default="PENDING"),
    )
    op.add_column(
        table, sa.Column("version", sa.Integer(), nullable=False, server_default="1")
    )
    op.add_column(table, sa.Column("reviewed_draft", sa.JSON()))
    op.add_column(table, sa.Column("decision_hash", sa.String(64)))
    for name in ("created_at", "updated_at"):
        op.add_column(
            table,
            sa.Column(
                name,
                sa.DateTime(timezone=True),
                nullable=False,
                server_default=sa.func.now(),
            ),
        )


def downgrade() -> None:
    """Remove the Phase 4B ledger and review additions on explicit rollback."""
    table = "transaction_candidates"
    op.drop_constraint("fk_candidate_posting", table, type_="foreignkey")
    op.drop_index("ix_transaction_candidates_transaction_id", table_name=table)
    for name in (
        "transaction_id",
        "status",
        "version",
        "reviewed_draft",
        "decision_hash",
        "created_at",
        "updated_at",
    ):
        op.drop_column(table, name)
    op.drop_table("transaction_revisions")
    op.drop_table("transactions")
