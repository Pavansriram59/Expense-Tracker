"""Add split allocations, friend contacts and immutable cash events."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0010_split_ledger"
down_revision = "0009_category_catalog"
branch_labels = None
depends_on = None


def timestamps() -> tuple[sa.Column, sa.Column]:
    """Build required ORM timestamps for each new entity table."""
    return (
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
    )


def upgrade() -> None:
    """Create Phase 06 tables without altering existing ledger data."""
    op.create_table(
        "friends",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(150), nullable=False),
        sa.Column("archived", sa.Boolean(), nullable=False),
        *timestamps(),
    )
    op.create_index("ix_friends_user_id", "friends", ["user_id"])
    op.create_table(
        "split_bills",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("transaction_id", GUID(), sa.ForeignKey("transactions.id"), nullable=False, unique=True),
        sa.Column("gross_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("refunded_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("personal_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("strategy", sa.String(10), nullable=False),
        sa.Column("version", sa.Integer(), nullable=False),
        sa.CheckConstraint(
            "gross_amount > 0 AND refunded_amount >= 0 AND personal_amount >= 0"
            " AND refunded_amount + personal_amount <= gross_amount", name="ck_split_amounts",
        ),
        sa.CheckConstraint("strategy IN ('EQUAL', 'EXACT', 'PERCENTAGE')", name="ck_split_strategy"),
        *timestamps(),
    )
    op.create_index("ix_split_bills_user_id", "split_bills", ["user_id"])
    op.create_table(
        "split_bill_members",
        sa.Column("split_id", GUID(), sa.ForeignKey("split_bills.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("friend_id", GUID(), sa.ForeignKey("friends.id"), primary_key=True),
        sa.Column("amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("settled_amount", sa.Numeric(14, 2), nullable=False),
        sa.CheckConstraint("amount >= settled_amount AND settled_amount >= 0", name="ck_split_member_amounts"),
    )
    op.create_index("ix_split_bill_members_friend_id", "split_bill_members", ["friend_id"])
    op.create_table(
        "split_revisions",
        sa.Column("split_id", GUID(), sa.ForeignKey("split_bills.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("version", sa.Integer(), primary_key=True),
        sa.Column("snapshot", sa.JSON(), nullable=False),
    )
    op.create_table(
        "settlements",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("split_id", GUID(), sa.ForeignKey("split_bills.id"), nullable=False),
        sa.Column("friend_id", GUID(), sa.ForeignKey("friends.id")),
        sa.Column("account_id", GUID(), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("kind", sa.String(8), nullable=False),
        sa.Column("reverses_id", GUID(), sa.ForeignKey("settlements.id"), unique=True),
        sa.Column("request_key", sa.String(128)),
        sa.Column("request_hash", sa.String(64)),
        sa.UniqueConstraint("user_id", "request_key", name="uq_settlement_request"),
        sa.CheckConstraint("amount > 0", name="ck_settlement_positive"),
        sa.CheckConstraint(
            "(kind = 'REFUND' AND friend_id IS NULL AND reverses_id IS NULL)"
            " OR (kind = 'RECEIPT' AND friend_id IS NOT NULL AND reverses_id IS NULL)"
            " OR (kind = 'REVERSAL' AND friend_id IS NOT NULL AND reverses_id IS NOT NULL)",
            name="ck_settlement_kind",
        ),
        *timestamps(),
    )
    op.create_index("ix_settlements_user_id", "settlements", ["user_id"])
    op.create_index("ix_settlements_split_id", "settlements", ["split_id"])


def downgrade() -> None:
    """Refuse a downgrade that would discard recorded cash effects."""
    count = op.get_bind().execute(sa.text("SELECT count(*) FROM settlements")).scalar_one()
    if count:
        raise RuntimeError("Cannot downgrade with split cash history. Restore a database backup instead.")
    for table in ("settlements", "split_revisions", "split_bill_members", "split_bills", "friends"):
        op.drop_table(table)
