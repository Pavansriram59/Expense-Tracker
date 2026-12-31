"""Add additive standing and total flags to budgets."""

import sqlalchemy as sa
from alembic import op

revision = "0017_standing_budgets"
down_revision = "0016_gmail_history"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Keep all existing budgets as legacy monthly category limits."""
    op.add_column("budgets", sa.Column("is_standing", sa.Boolean(), server_default=sa.false(), nullable=False))
    op.add_column("budgets", sa.Column("is_total", sa.Boolean(), server_default=sa.false(), nullable=False))


def downgrade() -> None:
    """Remove standing/total flags without touching ledger data."""
    op.drop_column("budgets", "is_total")
    op.drop_column("budgets", "is_standing")
