"""Add owner-scoped learned merchant/VPA category rules."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0019_merchant_category_rules"
down_revision = "0018_split_groups"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create additive merchant_category_rules table."""
    op.create_table(
        "merchant_category_rules",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("direction", sa.String(8), nullable=False),
        sa.Column("normalized_payee", sa.String(200), nullable=False),
        sa.Column("category", sa.String(80), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint(
            "user_id", "direction", "normalized_payee", name="uq_merchant_category_rule",
        ),
        sa.CheckConstraint(
            "direction IN ('INCOME', 'EXPENSE')", name="ck_merchant_category_rule_direction",
        ),
    )
    op.create_index("ix_merchant_category_rules_user_id", "merchant_category_rules", ["user_id"])


def downgrade() -> None:
    """Drop merchant_category_rules table."""
    op.drop_index("ix_merchant_category_rules_user_id", table_name="merchant_category_rules")
    op.drop_table("merchant_category_rules")
