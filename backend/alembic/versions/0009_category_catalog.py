"""Add the custom category catalog without changing historical labels."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0009_category_catalog"
down_revision = "0008_transaction_ledger"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Create owner-specific category choices."""
    op.create_table(
        "categories",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("direction", sa.String(7), nullable=False),
        sa.Column("name", sa.String(80), nullable=False),
        sa.Column("name_key", sa.String(240), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("user_id", "direction", "name_key", name="uq_category_owner_direction_name"),
        sa.CheckConstraint("direction IN ('INCOME', 'EXPENSE')", name="ck_category_direction"),
    )


def downgrade() -> None:
    """Remove the new catalog only."""
    op.drop_table("categories")
