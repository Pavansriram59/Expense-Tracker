"""Exact-money input and authoritative budget progress."""

from decimal import Decimal
from typing import Annotated
from uuid import UUID

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StringConstraints

from app.modules.finance_periods import Month
from app.modules.transactions.schemas import Money


def _positive_money(value: str) -> str:
    if Decimal(value) <= 0:
        raise ValueError("Amount must be positive.")
    return value


PositiveMoney = Annotated[Money, AfterValidator(_positive_money)]


class BudgetInput(BaseModel):
    """Editable monthly limit and optional in-app alert."""

    model_config = ConfigDict(extra="forbid")
    month: Month
    category: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)]
    limit_amount: PositiveMoney
    threshold_percent: Annotated[int, Field(strict=True, ge=1, le=100)] | None = 80


class BudgetView(BudgetInput):
    """A monthly limit compared with net confirmed personal spending."""

    id: UUID
    currency: str
    spent: str
    remaining: str
    overspent_amount: str
    utilization_percent: str
    threshold_reached: bool
    overspent: bool
