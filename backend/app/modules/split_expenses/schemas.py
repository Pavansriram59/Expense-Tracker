"""Wire contracts for owner-scoped split allocations and friends."""

from decimal import Decimal
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from app.modules.transactions.schemas import Money

Strategy = Literal["EQUAL", "EXACT", "PERCENTAGE"]
Version = Annotated[int, Field(strict=True, ge=1)]
Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=150)]


class Input(BaseModel):
    """Reject fields that are not part of the financial contract."""

    model_config = ConfigDict(extra="forbid")


class FriendCreate(Input):
    """Create an owner-private contact."""

    name: Name


class FriendEdit(Input):
    """Edit contact metadata without deleting historical references."""

    name: Name | None = None
    archived: bool | None = None


class FriendView(BaseModel):
    """One contact and the outstanding amounts in each currency."""

    id: UUID
    name: str
    archived: bool
    balances: dict[str, str]


class Member(Input):
    """A friend and their optional exact amount or percentage."""

    friend_id: UUID
    value: Money | None = None


class Allocation(Input):
    """Allocation inputs only; never trust a client-computed total."""

    strategy: Strategy
    members: Annotated[list[Member], Field(min_length=1, max_length=100)]
    personal_value: Money | None = None


class SplitEdit(Input):
    """Replace shares at a specific version."""

    version: Version
    allocation: Allocation


class SplitCreate(SplitEdit):
    """Allocate an existing posted expense."""

    transaction_id: UUID


class ShareView(BaseModel):
    """A friend's original obligation after refunds and net collections."""

    friend_id: UUID
    amount: str
    settled_amount: str
    outstanding_amount: str


class SplitView(BaseModel):
    """Gross payment, net personal expense, and friend obligations."""

    id: UUID
    transaction_id: UUID
    description: str | None
    currency: str
    gross_amount: str
    refunded_amount: str
    personal_amount: str
    strategy: Strategy
    version: int
    voided: bool
    shares: list[ShareView]


def money(amount: Decimal) -> str:
    """Render an exact decimal with two fractional digits."""
    return f"{amount:.2f}"
