"""Create expected payment schedules, occurrences and preference tables."""

import sqlalchemy as sa
from alembic import op

from app.db.base import GUID

revision = "0014_recurring_finance"
down_revision = "0013_financial_planning"
branch_labels = None
depends_on = None


def timestamps() -> tuple[sa.Column, sa.Column]:
    """Use the application's existing UTC timestamp representation."""
    return tuple(sa.Column(name, sa.DateTime(timezone=True), nullable=False) for name in ("created_at", "updated_at"))


def upgrade() -> None:
    """Add recurring data without copying or changing any financial transactions."""
    op.create_table(
        "recurring_schedules",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("account_id", GUID(), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("terms", sa.JSON(), nullable=False), sa.Column("currency", sa.String(3), nullable=False),
        sa.Column("status", sa.String(9), nullable=False), sa.Column("version", sa.Integer(), nullable=False),
        sa.Column("cursor", sa.Date()), sa.Column("effective_from", sa.Date(), nullable=False), *timestamps(),
    )
    op.create_index("ix_recurring_schedules_owner", "recurring_schedules", ["user_id", "status"])
    op.create_table(
        "recurring_occurrences",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("schedule_id", GUID(), sa.ForeignKey("recurring_schedules.id", ondelete="CASCADE"), nullable=False),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("due_date", sa.Date(), nullable=False), sa.Column("snapshot", sa.JSON(), nullable=False),
        sa.Column("transaction_id", GUID(), sa.ForeignKey("transactions.id", ondelete="SET NULL")),
        sa.Column("dismissed", sa.Boolean(), nullable=False), sa.Column("attempts", sa.Integer(), nullable=False),
        sa.Column("last_error", sa.String(80)), sa.Column("last_error_detail", sa.String(300)),
        *timestamps(),
        sa.UniqueConstraint("schedule_id", "due_date", name="uq_recurring_schedule_date"),
        sa.UniqueConstraint("transaction_id", name="uq_recurring_transaction"),
    )
    op.create_index("ix_recurring_occurrences_owner_due", "recurring_occurrences", ["user_id", "due_date"])
    op.create_table(
        "recurring_confirmation_attempts",
        sa.Column("occurrence_id", GUID(), sa.ForeignKey("recurring_occurrences.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("sequence", sa.Integer(), primary_key=True),
        sa.Column("recorded_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("request_key", sa.String(128), nullable=False), sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("transaction_id", GUID(), sa.ForeignKey("transactions.id", ondelete="SET NULL")),
        sa.Column("error_code", sa.String(80)),
    )
    op.create_index("ix_recurring_attempt_request", "recurring_confirmation_attempts", ["occurrence_id", "request_key"])
    op.create_table(
        "recurring_reminder_preferences",
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), primary_key=True),
        sa.Column("enabled", sa.Boolean(), nullable=False), sa.Column("lead_days", sa.Integer(), nullable=False),
    )


def downgrade() -> None:
    """Do not silently erase expected or reconciled payment history."""
    schedules = sa.table("recurring_schedules", sa.column("id"))
    preferences = sa.table("recurring_reminder_preferences", sa.column("user_id"))
    for table in (schedules, preferences):
        if op.get_bind().scalar(sa.select(table.c[0]).limit(1)) is not None:
            raise RuntimeError("Cannot discard existing schedules or reminder preferences.")
    for name in ("recurring_reminder_preferences", "recurring_confirmation_attempts", "recurring_occurrences", "recurring_schedules"):
        op.drop_table(name)
