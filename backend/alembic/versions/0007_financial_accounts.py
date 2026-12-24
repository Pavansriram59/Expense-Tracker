"""Add owner-scoped financial accounts without modifying existing tables."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0007_financial_accounts"
down_revision = "0006_email_connections"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create the financial account store."""
    op.create_table(
        "accounts",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(100), nullable=False),
        sa.Column("account_type", sa.String(20), nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("opening_balance", sa.Numeric(14, 2), nullable=False),
        sa.Column("current_balance", sa.Numeric(14, 2), nullable=False),
        sa.Column("account_number_suffix", sa.String(4)),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("archived_at", sa.DateTime(timezone=True)),
        sa.CheckConstraint(
            "account_type IN ('BANK', 'CASH', 'CREDIT_CARD', 'UPI_WALLET')",
            name="ck_accounts_type",
        ),
        sa.CheckConstraint(
            "(account_type = 'CREDIT_CARD' AND opening_balance <= 0) OR "
            "(account_type <> 'CREDIT_CARD' AND opening_balance >= 0)",
            name="ck_accounts_opening_sign",
        ),
    )
    op.create_index("ix_accounts_user_id", "accounts", ["user_id"])


def downgrade() -> None:
    """Remove the table introduced by this revision."""
    op.drop_table("accounts")
