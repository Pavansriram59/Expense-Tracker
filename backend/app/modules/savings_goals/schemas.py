"""Wire contracts for goal targets and allocation history."""

from datetime import UTC, date, datetime
from decimal import Decimal
from typing import Annotated
from uuid import UUID

from pydantic import BaseModel, ConfigDict, StringConstraints, field_serializer

from app.modules.budgets.schemas import PositiveMoney
from app.modules.split_expenses.schemas import money


class GoalInput(BaseModel):
    """Editable goal metadata."""

    model_config = ConfigDict(extra="forbid")
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]
    target_amount: PositiveMoney
    target_date: date | None = None


class GoalView(GoalInput):
    """A savings target and authoritative progress."""

    id: UUID
    currency: str
    contributed: str
    remaining: str
    progress_percent: str
    completed: bool


class ContributionInput(BaseModel):
    """Record a positive virtual allocation."""

    model_config = ConfigDict(extra="forbid")
    amount: PositiveMoney


class ContributionView(BaseModel):
    """One contribution without its internal retry key."""

    model_config = ConfigDict(from_attributes=True)
    id: UUID
    amount: Decimal
    created_at: datetime

    @field_serializer("amount")
    def serialize_amount(self, value: Decimal) -> str:
        """Return fixed-point money."""
        return money(value)

    @field_serializer("created_at")
    def serialize_time(self, value: datetime) -> str:
        """Return UTC even for test databases without offset storage."""
        timestamp = value.replace(tzinfo=UTC) if value.tzinfo is None else value.astimezone(UTC)
        return timestamp.isoformat()
