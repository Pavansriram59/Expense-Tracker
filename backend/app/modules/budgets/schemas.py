"""Exact-money input and authoritative budget progress."""

from decimal import Decimal
from typing import Annotated, Self
from uuid import UUID

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StringConstraints, model_validator

from app.modules.finance_periods import Month
from app.modules.transactions.schemas import Money

TOTAL_BUDGET_LABEL = "Total budget"


def _positive_money(value: str) -> str:
    if Decimal(value) <= 0:
        raise ValueError("Amount must be positive.")
    return value


PositiveMoney = Annotated[Money, AfterValidator(_positive_money)]


class BudgetInput(BaseModel):
    """Editable monthly or standing limit and optional in-app alert."""

    model_config = ConfigDict(extra="forbid")
    month: Month
    category: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)] = TOTAL_BUDGET_LABEL
    limit_amount: PositiveMoney
    threshold_percent: Annotated[int, Field(strict=True, ge=1, le=100)] | None = 80
    is_standing: bool = False
    is_total: bool = False

    @model_validator(mode="after")
    def normalize_total_category(self) -> Self:
        """Keep total budget labels canonical so they never collide with user categories."""
        if self.is_total:
            self.category = TOTAL_BUDGET_LABEL
        return self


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
