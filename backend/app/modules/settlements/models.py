"""Immutable split-related cash events, separate from ledger income."""

from decimal import Decimal
from uuid import UUID

from sqlalchemy import CheckConstraint, ForeignKey, Numeric, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import GUID, Base, TimestampMixin, UUIDPrimaryKeyMixin


class Settlement(Base, UUIDPrimaryKeyMixin, TimestampMixin):
    """An inbound friend receipt, its counter-entry, or a merchant refund."""

    __tablename__ = "settlements"
    __table_args__ = (
        UniqueConstraint("user_id", "request_key", name="uq_settlement_request"),
        CheckConstraint("amount > 0", name="ck_settlement_positive"),
        CheckConstraint(
            "(kind = 'REFUND' AND friend_id IS NULL AND reverses_id IS NULL)"
            " OR (kind = 'RECEIPT' AND friend_id IS NOT NULL AND reverses_id IS NULL)"
            " OR (kind = 'REVERSAL' AND friend_id IS NOT NULL AND reverses_id IS NOT NULL)",
            name="ck_settlement_kind",
        ),
    )

    user_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("users.id", ondelete="CASCADE"), index=True)
    split_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("split_bills.id"), index=True)
    friend_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("friends.id"))
    account_id: Mapped[UUID] = mapped_column(GUID, ForeignKey("accounts.id"))
    currency: Mapped[str] = mapped_column(String(3))
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2))
    kind: Mapped[str] = mapped_column(String(8))
    reverses_id: Mapped[UUID | None] = mapped_column(GUID, ForeignKey("settlements.id"), unique=True)
    request_key: Mapped[str | None] = mapped_column(String(128))
    request_hash: Mapped[str | None] = mapped_column(String(64))
