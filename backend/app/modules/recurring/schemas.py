"""Typed contracts for schedules, their occurrence history and reminder preferences."""

from datetime import date, datetime
from typing import Annotated, Literal, Self
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.modules.budgets.schemas import PositiveMoney
from app.modules.transactions.schemas import Category, Description

Frequency = Literal["DAILY", "WEEKLY", "MONTHLY", "YEARLY"]
State = Literal["ACTIVE", "PAUSED", "CANCELLED"]
Lead = Annotated[int, Field(strict=True, ge=0, le=30)]
Version = Annotated[int, Field(strict=True, ge=1)]


class Input(BaseModel):
    """Reject unexpected financial inputs."""

    model_config = ConfigDict(extra="forbid")


class ScheduleInput(Input):
    """Plan an exact expected payment against one owned account."""

    name: Description
    account_id: UUID
    transaction_type: Literal["INCOME", "EXPENSE"]
    amount: PositiveMoney
    frequency: Frequency
    start_date: date
    end_date: date | None = None
    category: Category | None = None
    reminder_days: Lead | None = None

    @model_validator(mode="after")
    def ordered_dates(self) -> Self:
        """Keep the inclusive end date within the supported calendar."""
        end = self.end_date or self.start_date
        if not date(1900, 1, 1) <= self.start_date <= end <= date(9998, 12, 31):
            raise ValueError("Choose an ordered date range between years 1900 and 9998.")
        return self


class ScheduleEdit(ScheduleInput):
    """Replace mutable terms using the current schedule version."""

    version: Version


class StateInput(Input):
    """Transition an existing version of a schedule."""

    status: State
    version: Version


class ScheduleView(ScheduleInput):
    """Read the schedule terms and first upcoming date."""

    id: UUID
    currency: str
    status: State
    version: int
    next_due_date: date | None


class Preferences(Input):
    """Bill reminder defaults for one owner."""

    enabled: bool = True
    lead_days: Lead = 3


class ConfirmInput(Input):
    """Explicitly report a real payment or select an existing posting."""

    payment_date: date | None = None
    transaction_id: UUID | None = None

    @model_validator(mode="after")
    def one_payment_target(self) -> Self:
        """Require one confirmation mode, never both."""
        if (self.payment_date is None) == (self.transaction_id is None):
            raise ValueError("Choose a payment date or an existing transaction.")
        return self


class OccurrenceView(BaseModel):
    """One expected payment with its current ledger and reminder status."""

    id: UUID
    schedule_id: UUID
    name: str
    transaction_type: Literal["INCOME", "EXPENSE"]
    amount: str
    currency: str
    due_date: date
    status: Literal["UPCOMING", "DUE", "OVERDUE", "PAID", "CANCELLED"]
    transaction_id: UUID | None
    reminder_at: date | None
    reminder_visible: bool
    dismissed: bool
    attempts: int
    last_error: str | None
    last_error_detail: str | None


class Workspace(BaseModel):
    """Planning data refreshed without ever posting a transaction."""

    schedules: list[ScheduleView]
    upcoming: list[OccurrenceView]
    preferences: Preferences
    more_due: bool


class AttemptView(BaseModel):
    """Audit record without internal request keys."""

    sequence: int
    recorded_at: datetime
    outcome: Literal["FAILED", "CONFIRMED"]
    error_code: str | None
    transaction_id: UUID | None
