"""SQLAlchemy persistence for unposted observations and their import provenance."""

from uuid import UUID

from sqlalchemy import JSON, ForeignKey, String, UniqueConstraint, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import Mapped, mapped_column

from app.core.exceptions import ConflictException
from app.db.base import Base, GUID, TimestampMixin, UUIDPrimaryKeyMixin

from .contracts import NormalizedTransaction, SourceMetadata


class PendingCandidate(UUIDPrimaryKeyMixin, TimestampMixin, Base):
    """A pending observation. Its source scope identifies retry deliveries."""

    __tablename__ = "transaction_candidates"
    __table_args__ = (
        UniqueConstraint(
            "owner_id",
            "source",
            "namespace",
            "delivery_id",
            name="uq_candidate_delivery",
        ),
    )
    owner_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id"))
    source: Mapped[str] = mapped_column(String(32))
    namespace: Mapped[str] = mapped_column(String(200))
    delivery_id: Mapped[str] = mapped_column(String(200))
    import_batch_id: Mapped[UUID | None] = mapped_column(GUID)
    facts: Mapped[dict] = mapped_column(JSON)
    transaction_id: Mapped[UUID | None] = mapped_column(
        GUID, ForeignKey("transactions.id"), index=True
    )
    status: Mapped[str] = mapped_column(String(12), default="PENDING")
    version: Mapped[int] = mapped_column(default=1)
    reviewed_draft: Mapped[dict | None] = mapped_column(JSON)
    decision_hash: Mapped[str | None] = mapped_column(String(64))
    primary_candidate_id: Mapped[UUID | None] = mapped_column(
        GUID, ForeignKey("transaction_candidates.id"), index=True
    )
    reconciliation: Mapped[dict | None] = mapped_column(JSON)


class CandidateRepository:
    """Stage observations atomically in the caller's transaction."""

    def __init__(self, db: AsyncSession) -> None:
        self.db = db

    async def contains(self, owner: UUID, source: str, metadata: SourceMetadata) -> bool:
        """Find a previously observed provider delivery without fetching its raw content."""
        existing = await self.db.scalar(select(PendingCandidate.id).filter_by(
            owner_id=owner, source=source, namespace=metadata.namespace, delivery_id=metadata.delivery_id,
        ))
        return existing is not None

    async def stage(
        self, owner: UUID, metadata: SourceMetadata, item: NormalizedTransaction
    ) -> UUID:
        """Return the first candidate for a replay, and reject conflicting contents."""
        row, _ = await self.stage_with_outcome(owner, metadata, item)
        return row.id

    async def stage_with_outcome(
        self, owner: UUID, metadata: SourceMetadata, item: NormalizedTransaction
    ) -> tuple[PendingCandidate, bool]:
        """Return the observation and whether this delivery inserted it."""
        key = dict(
            owner_id=owner,
            source=item.source,
            namespace=metadata.namespace,
            delivery_id=metadata.delivery_id,
        )
        row = PendingCandidate(
            **key,
            import_batch_id=metadata.import_batch_id,
            facts=item.model_dump(mode="json"),
        )
        try:
            async with self.db.begin_nested():
                self.db.add(row)
                await self.db.flush()
        except IntegrityError:
            existing = await self.db.scalar(select(PendingCandidate).filter_by(**key))
            if existing is None:
                raise
            if NormalizedTransaction.model_validate(existing.facts) != item:
                raise ConflictException(
                    detail="Delivery ID already used for different facts",
                    code="DELIVERY_CONFLICT",
                )
            return existing, False
        return row, True

    async def batch_candidates(self, owner: UUID, batch_id: UUID) -> list[UUID]:
        """List candidate IDs first observed in a user's import batch."""
        query = (
            select(PendingCandidate.id)
            .where(
                PendingCandidate.owner_id == owner,
                PendingCandidate.import_batch_id == batch_id,
            )
            .order_by(PendingCandidate.id)
        )
        return list(await self.db.scalars(query))
