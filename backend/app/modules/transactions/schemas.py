"""Exact-money ledger and source review contracts."""

from datetime import UTC, datetime
from decimal import Decimal
from typing import Annotated, Literal, Self
from uuid import UUID

from pydantic import (
    AwareDatetime,
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    field_serializer,
    field_validator,
    model_validator,
)

from app.modules.ingestion.contracts import NormalizedTransaction, ObservationFacts, Reference

Kind = Literal["INCOME", "EXPENSE", "TRANSFER"]
SourceKind = Literal["MANUAL", "SMS", "GMAIL"]
CandidateStatus = Literal["PENDING", "CONFIRMED", "REJECTED", "DUPLICATE"]
Money = Annotated[str, StringConstraints(pattern=r"^[0-9]{1,12}(\.[0-9]{1,2})?$")]
Category = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)
]
Description = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=200)
]
Notes = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1000)
]
Method = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40)
]


class Draft(BaseModel):
    """Editable ledger fields; no client-supplied balance or owner."""

    model_config = ConfigDict(extra="forbid")
    transaction_type: Kind
    account_id: UUID
    to_account_id: UUID | None = None
    amount: Money
    currency: Annotated[str, StringConstraints(pattern=r"^[A-Za-z]{3}$", to_upper=True)]
    transaction_date: AwareDatetime
    category: Category | None = None
    description: Description | None = None
    notes: Notes | None = None
    payment_method: Method | None = None

    @field_validator("amount")
    @classmethod
    def normalize_amount(cls, value: str) -> str:
        """Normalize equivalent wire representations for idempotency."""
        amount = Decimal(value)
        if amount <= 0:
            raise ValueError("Amount must be positive.")
        return f"{amount:.2f}"

    @field_validator("transaction_date")
    @classmethod
    def normalize_date(cls, value: datetime) -> datetime:
        """Record the same instant in UTC."""
        return value.astimezone(UTC)

    @model_validator(mode="after")
    def valid_legs(self) -> Self:
        """Enforce an uncategorized, distinct second leg only for transfers."""
        if self.transaction_type == "TRANSFER":
            if (
                self.to_account_id is None
                or self.to_account_id == self.account_id
                or self.category is not None
            ):
                raise ValueError(
                    "A transfer requires distinct accounts and cannot have a category."
                )
        elif self.to_account_id is not None:
            raise ValueError("Only a transfer can specify a destination account.")
        return self


class RevisionDraft(BaseModel):
    """An edit guarded by the revision the caller observed."""

    model_config = ConfigDict(extra="forbid")
    version: Annotated[int, Field(strict=True, ge=1)]
    draft: Draft


class TransactionFilters(BaseModel):
    """Bounded page and filter parameters for ledger reads."""

    page: int = Field(1, ge=1, le=1_000_000)
    limit: int = Field(25, ge=1, le=100)
    q: Description | None = None
    account_id: UUID | None = None
    category: Category | None = None
    type: Kind | None = None
    source: SourceKind | None = None
    date_from: AwareDatetime | None = None
    date_to: AwareDatetime | None = None
    min_amount: Money | None = None
    max_amount: Money | None = None
    include_voided: bool = False

    @model_validator(mode="after")
    def valid_ranges(self) -> Self:
        """Reject ranges with reversed endpoints."""
        if self.date_from and self.date_to and self.date_from > self.date_to:
            raise ValueError("Start date must not be after end date.")
        if (
            self.min_amount
            and self.max_amount
            and Decimal(self.min_amount) > Decimal(self.max_amount)
        ):
            raise ValueError("Minimum amount must not exceed maximum amount.")
        return self


class ReconciliationLink(BaseModel):
    """Stored explanation for linked provenance, without personal identifiers."""

    method: Literal["AUTOMATIC", "USER"]
    reasons: list[str]


class CandidateMatch(BaseModel):
    """One current review suggestion, not a permission to post."""

    candidate_id: UUID
    transaction_id: UUID | None
    source: SourceKind
    merchant: str | None
    timestamp: AwareDatetime | None
    reasons: list[str]
    occurrence_id: UUID | None = None


class SourceView(BaseModel):
    """Minimized, original observation linked to a ledger entry."""

    id: UUID
    source: SourceKind
    namespace: str
    message_id: str
    import_batch_id: UUID | None
    transaction_id: UUID | None
    primary_candidate_id: UUID | None = None
    reconciliation: ReconciliationLink | None = None
    facts: NormalizedTransaction
    created_at: datetime
    updated_at: datetime

    @field_validator("created_at", "updated_at")
    @classmethod
    def utc_times(cls, value: datetime) -> datetime:
        """Restore UTC if the database dialect returned a naive timestamp."""
        return value.replace(tzinfo=value.tzinfo or UTC).astimezone(UTC)


class CandidateView(SourceView):
    """Review state, kept separately from immutable normalized facts."""

    status: CandidateStatus
    draft: Draft | None
    version: int
    sources: list[SourceView] = Field(default_factory=list)


class CandidateCreate(BaseModel):
    """Structured input for staging, without accessing providers."""

    model_config = ConfigDict(extra="forbid")
    source: SourceKind
    namespace: Reference
    message_id: Reference
    import_batch_id: UUID | None = None
    confidence: Annotated[
        str, StringConstraints(pattern=r"^(0(\.[0-9]{1,6})?|1(\.0{1,6})?)$")
    ]
    facts: ObservationFacts

    @model_validator(mode="after")
    def complete_manual_observation(self) -> Self:
        """Keep manual delivery requirements and reject full account IDs from the SMS adapter."""
        if self.source == "MANUAL" and (
            self.facts.direction is None or self.facts.timestamp is None or self.facts.kind != "payment"
        ):
            raise ValueError("Manual observations require a payment direction and timestamp.")
        account = self.facts.account_reference
        if self.source == "SMS" and account is not None and (
            len(account) != 4 or not account.isascii() or not account.isdigit()
        ):
            raise ValueError("SMS account references must contain only the last four digits.")
        return self


class Decision(BaseModel):
    """Versioned, explicit review decision."""

    model_config = ConfigDict(extra="forbid")
    version: Annotated[int, Field(strict=True, ge=1)]
    action: Literal["CONFIRM", "REJECT", "DUPLICATE", "LINK_CANDIDATE"]
    draft: Draft | None = None
    transaction_id: UUID | None = None
    other_candidate_id: UUID | None = None
    allow_separate: bool = False
    occurrence_id: UUID | None = None

    @model_validator(mode="after")
    def valid_target(self) -> Self:
        """Disallow parameters belonging to a different action."""
        if (self.action == "DUPLICATE") != (self.transaction_id is not None):
            raise ValueError("Only duplicate decisions require a transaction ID.")
        if (self.action == "LINK_CANDIDATE") != (self.other_candidate_id is not None):
            raise ValueError("Only a pending link requires another candidate ID.")
        if self.action != "CONFIRM" and (self.draft is not None or self.allow_separate):
            raise ValueError("Only confirmation may include a draft or separate-payment approval.")
        if self.occurrence_id is not None and (self.action != "CONFIRM" or self.allow_separate):
            raise ValueError("Only confirmation can select a recurring occurrence.")
        return self


class AuditView(BaseModel):
    """Snapshot tied to a canonical revision."""

    model_config = ConfigDict(from_attributes=True)
    version: int
    operation: str
    recorded_at: datetime
    snapshot: dict

    @field_validator("recorded_at")
    @classmethod
    def utc_time(cls, value: datetime) -> datetime:
        """Return the audit instant in UTC."""
        return SourceView.utc_times(value)


class TransactionView(BaseModel):
    """Read model for a canonical ledger entry."""

    model_config = ConfigDict(from_attributes=True)
    id: UUID
    user_id: UUID
    account_id: UUID
    to_account_id: UUID | None
    transaction_type: Kind
    currency: str
    amount: Decimal
    original_amount: Decimal
    personal_amount: Decimal | None = None
    transaction_date: datetime
    category: str | None
    description: str | None
    notes: str | None
    payment_method: str | None
    status: Literal["CONFIRMED", "VOIDED"]
    version: int
    created_at: datetime
    updated_at: datetime
    voided_at: datetime | None
    needs_check: bool = False
    sources: list[SourceView] = Field(default_factory=list)
    audit: list[AuditView] = Field(default_factory=list)

    @field_serializer("amount", "original_amount", "personal_amount")
    def wire_amount(self, amount: Decimal | None) -> str | None:
        """Write an exact fixed-point JSON string, preserving null personal shares."""
        return f"{amount:.2f}" if amount is not None else None

    @field_validator("transaction_date", "created_at", "updated_at", "voided_at")
    @classmethod
    def utc_times(cls, value: datetime | None) -> datetime | None:
        """Return consistent UTC metadata across dialects."""
        return SourceView.utc_times(value) if value is not None else None


class Page[T](BaseModel):
    """Page without an expensive or drifting total count."""

    items: list[T]
    page: int
    limit: int
    has_more: bool
