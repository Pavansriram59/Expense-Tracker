"""Persist independent, owner-scoped savings allocations."""

from datetime import date, datetime
from decimal import Decimal
from uuid import UUID

from sqlalchemy import CheckConstraint, Date, DateTime, ForeignKey, Index, Numeric, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class SavingsGoal(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """A fixed-currency user target with optional deadline."""

    __tablename__ = "savings_goals"
    __table_args__ = (
        CheckConstraint("target_amount > 0", name="ck_savings_goal_target"),
        Index("ix_savings_goals_owner", "user_id", "created_at", "id"),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(100))
    currency: Mapped[str] = mapped_column(String(3))
    target_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    target_date: Mapped[date | None] = mapped_column(Date)


class SavingsContribution(Base, UUIDPrimaryKeyMixin):
    """An immutable allocation, never a posting or an account cash movement."""

    __tablename__ = "savings_contributions"
    __table_args__ = (
        CheckConstraint("amount > 0", name="ck_savings_contribution_amount"),
        UniqueConstraint("goal_id", "request_key", name="uq_savings_contribution_request"),
        Index("ix_savings_contributions_history", "goal_id", "created_at", "id"),
    )

    goal_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("savings_goals.id", ondelete="CASCADE"))
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    request_key: Mapped[str] = mapped_column(String(128))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
