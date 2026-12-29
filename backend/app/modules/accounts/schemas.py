"""Validated requests and exact-decimal responses for financial accounts."""

from datetime import datetime
from decimal import Decimal
from enum import StrEnum
from typing import Annotated, Self
from uuid import UUID

from pydantic import BaseModel, ConfigDict, StringConstraints, field_serializer, model_validator

Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]
Currency = Annotated[str, StringConstraints(pattern=r"^[A-Za-z]{3}$")]
Suffix = Annotated[str, StringConstraints(pattern=r"^[0-9]{4}$")]
Opening = Annotated[str, StringConstraints(pattern=r"^-?[0-9]{1,12}(\.[0-9]{1,2})?$")]


class AccountType(StrEnum):
    """Wire values for supported financial account types."""

    BANK = "BANK"
    CASH = "CASH"
    CREDIT_CARD = "CREDIT_CARD"
    UPI_WALLET = "UPI_WALLET"


class AccountCreate(BaseModel):
    """New account metadata and its initial signed position."""

    model_config = ConfigDict(extra="forbid")
    name: Name
    account_type: AccountType
    currency: Currency = "INR"
    opening_balance: Opening = "0.00"
    account_number_suffix: Suffix | None = None

    @model_validator(mode="after")
    def check_opening_position(self) -> Self:
        """Enforce the sign convention at the API boundary."""
        amount = Decimal(self.opening_balance)
        if self.account_type == AccountType.CREDIT_CARD and amount > 0:
            raise ValueError("An opening card liability must be zero or negative.")
        if self.account_type != AccountType.CREDIT_CARD and amount < 0:
            raise ValueError("An opening asset balance must be zero or positive.")
        return self


class AccountUpdate(BaseModel):
    """Edit metadata or opening balance without losing confirmed transaction effects."""

    model_config = ConfigDict(extra="forbid")
    name: Name | None = None
    account_number_suffix: Suffix | None = None
    opening_balance: Opening | None = None

    @model_validator(mode="after")
    def check_explicit_fields(self) -> Self:
        """Reject explicit nulls for required fields while allowing suffix clearing."""
        if "name" in self.model_fields_set and self.name is None:
            raise ValueError("Account name cannot be null.")
        if "opening_balance" in self.model_fields_set and self.opening_balance is None:
            raise ValueError("Opening balance cannot be null.")
        return self


class AccountResponse(BaseModel):
    """Full financial account representation."""

    model_config = ConfigDict(from_attributes=True)
    id: UUID
    user_id: UUID
    name: str
    account_type: AccountType
    currency: str
    opening_balance: Decimal
    current_balance: Decimal
    account_number_suffix: str | None
    created_at: datetime
    updated_at: datetime
    archived_at: datetime | None

    @field_serializer("opening_balance", "current_balance")
    def format_amount(self, value: Decimal) -> str:
        """Emit a fixed-point string without binary floating point."""
        return format(value, ".2f")
