"""Fixed-point input and immutable cash event response contracts."""

from datetime import datetime
from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from fastapi import Header
from pydantic import BaseModel, ConfigDict, field_serializer, field_validator

from app.modules.split_expenses.schemas import Input, Version
from app.modules.transactions.schemas import Money, SourceView

RequestKey = Annotated[str, Header(alias="Idempotency-Key", pattern=r"^[A-Za-z0-9_.:-]{1,128}$")]


class CashAmount(Input):
    """Positive fixed-point amount shared by receipts and refunds."""

    amount: Money

    @field_validator("amount")
    @classmethod
    def normalize(cls, value: str) -> str:
        """Normalize equivalent request amounts before hashing."""
        amount = Decimal(value)
        if amount <= 0:
            raise ValueError("Amount must be positive.")
        return f"{amount:.2f}"


class Receipt(CashAmount):
    """Collect part or all of a particular friend's share."""

    split_id: UUID
    friend_id: UUID
    account_id: UUID


class Refund(CashAmount):
    """Refund part or all of the remaining posted expense."""

    version: Version


class CashEventView(BaseModel):
    """Cash history without owner-internal idempotency metadata."""

    model_config = ConfigDict(from_attributes=True)
    id: UUID
    split_id: UUID
    friend_id: UUID | None
    account_id: UUID
    currency: str
    amount: Decimal
    kind: Literal["RECEIPT", "REFUND", "REVERSAL"]
    reverses_id: UUID | None
    created_at: datetime

    @field_serializer("amount")
    def wire_amount(self, value: Decimal) -> str:
        """Emit fixed-point money without a JSON floating point number."""
        return f"{value:.2f}"

    @field_validator("created_at")
    @classmethod
    def utc_time(cls, value: datetime) -> datetime:
        """Return an unambiguous receipt instant."""
        return SourceView.utc_times(value)
