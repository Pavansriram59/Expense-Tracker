"""Persist schedule state, expected dates and locally scoped reminder metadata."""

from datetime import date, datetime
from uuid import UUID

from sqlalchemy import JSON, Date, DateTime, ForeignKey, Index, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Schedule(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """An owner-scoped recurrence rule and durable iteration cursor."""

    __tablename__ = "recurring_schedules"
    __table_args__ = (Index("ix_recurring_schedules_owner", "user_id", "status"),)

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    account_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("accounts.id"))
    terms: Mapped[dict] = mapped_column(JSON)
    currency: Mapped[str] = mapped_column(String(3))
    status: Mapped[str] = mapped_column(String(9))
    version: Mapped[int]
    cursor: Mapped[date | None] = mapped_column(Date)
    effective_from: Mapped[date] = mapped_column(Date)


class Occurrence(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """An expected date; the nullable link is the sole connection to actual money."""

    __tablename__ = "recurring_occurrences"
    __table_args__ = (
        UniqueConstraint("schedule_id", "due_date", name="uq_recurring_schedule_date"),
        UniqueConstraint("transaction_id", name="uq_recurring_transaction"),
        Index("ix_recurring_occurrences_owner_due", "user_id", "due_date"),
    )

    schedule_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("recurring_schedules.id", ondelete="CASCADE"))
    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"))
    due_date: Mapped[date] = mapped_column(Date)
    snapshot: Mapped[dict] = mapped_column(JSON)
    transaction_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("transactions.id", ondelete="SET NULL"))
    dismissed: Mapped[bool]
    attempts: Mapped[int]
    last_error: Mapped[str | None] = mapped_column(String(80))
    last_error_detail: Mapped[str | None] = mapped_column(String(300))


class ConfirmationAttempt(Base):
    """Immutable audit of explicit confirmation attempts, including recoverable failures."""

    __tablename__ = "recurring_confirmation_attempts"
    __table_args__ = (Index("ix_recurring_attempt_request", "occurrence_id", "request_key"),)

    occurrence_id: Mapped[UUID] = mapped_column(
        GUID, ForeignKey("recurring_occurrences.id", ondelete="CASCADE"), primary_key=True,
    )
    sequence: Mapped[int] = mapped_column(primary_key=True)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    request_key: Mapped[str] = mapped_column(String(128))
    request_hash: Mapped[str] = mapped_column(String(64))
    transaction_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("transactions.id", ondelete="SET NULL"))
    error_code: Mapped[str | None] = mapped_column(String(80))


class ReminderPreference(Base):
    """User-level reminder settings; missing rows use product defaults."""

    __tablename__ = "recurring_reminder_preferences"

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    enabled: Mapped[bool]
    lead_days: Mapped[int]
