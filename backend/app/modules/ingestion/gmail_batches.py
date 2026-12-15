"""Durable, owner-scoped pagination and import counts."""

from datetime import UTC, date, datetime, timedelta
from typing import Literal, Self
from uuid import UUID

from pydantic import AwareDatetime, BaseModel, ConfigDict, field_validator, model_validator
from sqlalchemy import JSON, Date, DateTime, ForeignKey, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin


class GmailImportBatch(TimestampMixin, Base):
    """Server-only checkpoint; raw messages are never written to the database."""

    __tablename__ = "gmail_import_batches"
    owner_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    batch_id: Mapped[UUID] = mapped_column(GUID, primary_key=True)
    mailbox: Mapped[str] = mapped_column(String(64))
    date_from: Mapped[date] = mapped_column(Date)
    date_to: Mapped[date] = mapped_column(Date)
    status: Mapped[str] = mapped_column(String(32), default="running")
    cursor: Mapped[str | None] = mapped_column(String(2048))
    pending_ids: Mapped[list[str]] = mapped_column(JSON, default=list)
    at_last_page: Mapped[bool] = mapped_column(default=False)
    staged: Mapped[int] = mapped_column(default=0)
    duplicates: Mapped[int] = mapped_column(default=0)
    skipped: Mapped[int] = mapped_column(default=0)
    failed: Mapped[int] = mapped_column(default=0)
    attempts: Mapped[int] = mapped_column(default=0)
    error_code: Mapped[str | None] = mapped_column(String(40))
    retry_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class GmailImportRequest(BaseModel):
    """Start or continue a bounded Gmail backfill."""

    model_config = ConfigDict(extra="forbid")
    batch_id: UUID
    date_from: date | None = None
    date_to: date | None = None

    @model_validator(mode="after")
    def bounded_range(self) -> Self:
        """Require both endpoints together and limit the backfill window."""
        if (self.date_from is None) != (self.date_to is None):
            raise ValueError("Provide both UTC dates or neither.")
        if self.date_from and self.date_to and not (
            timedelta(days=1) <= self.date_to - self.date_from <= timedelta(days=90)
        ):
            raise ValueError("Choose an exclusive UTC date range of one to 90 days.")
        return self


class GmailImportStatus(BaseModel):
    """Public import progress without mailbox identifiers or provider cursors."""

    model_config = ConfigDict(from_attributes=True)
    batch_id: UUID
    date_from: date
    date_to: date
    status: Literal["running", "retry_wait", "reauthorization_required", "completed", "completed_with_errors", "failed"]
    staged: int
    duplicates: int
    skipped: int
    failed: int
    error_code: str | None
    retry_at: AwareDatetime | None
    created_at: AwareDatetime
    updated_at: AwareDatetime

    @field_validator("retry_at", "created_at", "updated_at", mode="before")
    @classmethod
    def utc_times(cls, value: datetime | None) -> datetime | None:
        """Restore the UTC zone when the database dialect drops it."""
        return value.replace(tzinfo=value.tzinfo or UTC).astimezone(UTC) if value is not None else None
