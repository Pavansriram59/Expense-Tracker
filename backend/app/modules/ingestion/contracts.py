"""Shared, provider-independent contracts for staged transaction ingestion."""

from datetime import UTC, datetime
from decimal import Decimal
from typing import Annotated, Literal, Protocol
from uuid import UUID

from pydantic import (
    AwareDatetime,
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    field_validator,
)

Reference = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=200)
]
Source = Annotated[str, StringConstraints(pattern=r"^[a-z][a-z0-9_]{0,31}$")]


class ObservationFacts(BaseModel):
    """Minimized transaction facts; unknown imported direction and time stay null."""

    model_config = ConfigDict(extra="forbid", frozen=True)
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    currency: Annotated[
        str,
        StringConstraints(
            strip_whitespace=True, to_upper=True, pattern=r"^[A-Za-z]{3}$"
        ),
    ]
    direction: Literal["debit", "credit"] | None = None
    timestamp: AwareDatetime | None = None
    kind: Literal["payment", "refund", "reversal"] = "payment"
    account_reference: Reference | None = None
    merchant: Reference | None = None
    external_reference: Reference | None = None

    @field_validator("amount", mode="before")
    @classmethod
    def reject_float(cls, value: object) -> object:
        """Require exact money inputs."""
        if isinstance(value, (float, bool)):
            raise ValueError("Use a decimal string for amounts")
        return value

    @field_validator("timestamp")
    @classmethod
    def utc_timestamp(cls, value: datetime | None) -> datetime | None:
        """Preserve the instant in UTC."""
        return value.astimezone(UTC) if value is not None else None


class Facts(ObservationFacts):
    """Complete manual input, preserving its required direction and timestamp."""

    direction: Literal["debit", "credit"]
    timestamp: AwareDatetime
    kind: Literal["payment"] = "payment"


class NormalizedTransaction(ObservationFacts):
    """Canonical observation before reconciliation or posting."""

    source: Source
    parse_confidence: Decimal = Field(ge=0, le=1)


class SourceMetadata(BaseModel):
    """Opaque identifiers scoped to a device or connected mailbox."""

    model_config = ConfigDict(extra="forbid", frozen=True)
    namespace: Reference
    delivery_id: Reference
    import_batch_id: UUID | None = None


class SourceAdapter[Input](Protocol):
    """Extract structured facts and confidence from a source-specific input."""

    @property
    def source(self) -> str:
        """Stable source key recorded on each observation."""
        ...

    def parse(self, value: Input) -> tuple[ObservationFacts, Decimal]: ...


def normalize[Input](
    adapter: SourceAdapter[Input], value: Input
) -> NormalizedTransaction:
    """Validate adapter output at the common ingestion boundary."""
    facts, confidence = adapter.parse(value)
    return NormalizedTransaction(
        **facts.model_dump(), source=adapter.source, parse_confidence=confidence
    )


def possible_match(left: NormalizedTransaction, right: NormalizedTransaction) -> bool:
    """Suggest review only for matching references and compatible payment facts."""
    return bool(
        left.external_reference
        and left.kind == right.kind == "payment"
        and left.direction is not None
        and left.external_reference == right.external_reference
        and left.account_reference
        and left.account_reference == right.account_reference
        and (left.amount, left.currency, left.direction)
        == (right.amount, right.currency, right.direction)
    )


class PendingStore(Protocol):
    """Persist one review candidate per scoped delivery."""

    async def stage(
        self, owner: UUID, metadata: SourceMetadata, item: NormalizedTransaction
    ) -> UUID: ...


class ImportTracker(Protocol):
    """Read durable provenance scoped to the authenticated owner."""

    async def batch_candidates(self, owner: UUID, batch_id: UUID) -> list[UUID]: ...


class LedgerWriter(Protocol):
    """Persistence boundary for a future atomic, user-confirmed ledger posting."""

    async def post_reviewed(
        self, owner: UUID, candidate_id: UUID, decision_id: UUID
    ) -> UUID:
        """Post once per decision and return the canonical ledger ID."""
        ...
