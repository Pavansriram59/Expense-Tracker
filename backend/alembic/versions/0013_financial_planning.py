"""Add budgets and independent savings allocations."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0013_financial_planning"
down_revision = "0012_candidate_reconciliation"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Add new tables without rewriting existing financial data."""
    op.create_table(
        "budgets",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("month", sa.String(7), nullable=False),
        sa.Column("category", sa.String(80), nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("limit_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("threshold_percent", sa.Integer()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.CheckConstraint("limit_amount > 0", name="ck_budget_limit"),
        sa.CheckConstraint("threshold_percent BETWEEN 1 AND 100", name="ck_budget_threshold"),
        sa.UniqueConstraint("user_id", "month", "currency", "category", name="uq_budgets_category_month"),
    )
    op.create_table(
        "savings_goals",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(100), nullable=False),
        sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("target_amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("target_date", sa.Date()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.CheckConstraint("target_amount > 0", name="ck_savings_goal_target"),
    )
    op.create_index("ix_savings_goals_owner", "savings_goals", ["user_id", "created_at", "id"])
    op.create_table(
        "savings_contributions",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("goal_id", GUID(), sa.ForeignKey("savings_goals.id", ondelete="CASCADE"), nullable=False),
        sa.Column("amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("request_key", sa.String(128), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.CheckConstraint("amount > 0", name="ck_savings_contribution_amount"),
        sa.UniqueConstraint("goal_id", "request_key", name="uq_savings_contribution_request"),
    )
    op.create_index("ix_savings_contributions_history", "savings_contributions", ["goal_id", "created_at", "id"])


def downgrade() -> None:
    """Refuse to discard existing user plans or contributions."""
    for name in ("budgets", "savings_goals"):
        table = sa.table(name, sa.column("id"))
        if op.get_bind().scalar(sa.select(table.c.id).limit(1)) is not None:
            raise RuntimeError("Cannot discard existing financial plans.")
    op.drop_table("savings_contributions")
    op.drop_table("savings_goals")
    op.drop_table("budgets")
